package com.swyp.picke.domain.recommendation.service;

import com.swyp.picke.domain.battle.entity.Battle;
import com.swyp.picke.domain.battle.entity.BattleOption;
import com.swyp.picke.domain.battle.entity.BattleTag;
import com.swyp.picke.domain.battle.repository.BattleOptionRepository;
import com.swyp.picke.domain.battle.repository.BattleRepository;
import com.swyp.picke.domain.battle.repository.BattleTagRepository;
import com.swyp.picke.domain.battle.service.BattleService;
import com.swyp.picke.domain.recommendation.dto.response.RecommendationListResponse;
import com.swyp.picke.domain.tag.enums.TagType;
import com.swyp.picke.domain.user.enums.PhilosopherType;
import com.swyp.picke.domain.user.service.UserService;
import com.swyp.picke.global.infra.s3.enums.FileCategory;
import com.swyp.picke.global.infra.s3.util.ResourceUrlProvider;
import com.swyp.picke.domain.vote.repository.BattleVoteRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RecommendationService {

    private static final int SAME_TYPE_COUNT = 3;
    private static final int OPPOSITE_TYPE_COUNT = 2;
    private static final int TOTAL_COUNT = SAME_TYPE_COUNT + OPPOSITE_TYPE_COUNT;
    /** 공용 캐시에 담는 인기 후보 수. 참여한 배틀을 빼고도 5개가 남을 만큼 넉넉히 둔다 (#812) */
    static final int POPULAR_CANDIDATE_LIMIT = 50;

    private final BattleService battleService;
    private final BattleRepository battleRepository;
    private final BattleOptionRepository battleOptionRepository;
    private final BattleTagRepository battleTagRepository;
    private final BattleVoteRepository battleVoteRepository;
    private final UserService userService;
    private final ResourceUrlProvider urlProvider;
    private final PopularBattleCache popularBattleCache;

    public RecommendationListResponse getInterestingBattles(Long battleId, Long userId) {
        battleService.findById(battleId);

        // 현재 유저의 철학자 유형 및 반대 유형
        // 유형이 없으면(유효 사후투표 5개 미만) 소크라테스로 보지 않고 일반 추천(인기순)으로 채운다 (PRD v1.1 7장)
        PhilosopherType myType = userService.getPhilosopherType(userId);
        PhilosopherType oppositeType = myType != null ? myType.getWorstMatch() : null;

        List<Long> sameTypeUserIds = findUserIdsByPhilosopherType(myType);
        List<Long> oppositeTypeUserIds = findUserIdsByPhilosopherType(oppositeType);
        List<Long> participatedBattleIds = battleVoteRepository.findParticipatedBattleIdsByUserId(userId);

        // 유형별 후보가 없으면 같은 유형·반대 유형 모두 인기순이 되므로 공용 인기 후보 캐시에서 고른다 (#812)
        if (sameTypeUserIds.isEmpty() && oppositeTypeUserIds.isEmpty()) {
            Optional<List<RecommendationListResponse.Item>> picked =
                    pickFromPopularCandidates(battleId, new HashSet<>(participatedBattleIds));
            if (picked.isPresent()) {
                return new RecommendationListResponse(picked.get(), null, false);
            }
        }

        // 제외 대상: 이미 참여한 배틀 + 지금 보고 있는 배틀
        List<Long> excludeBattleIds = new ArrayList<>(participatedBattleIds);
        excludeBattleIds.add(battleId);

        // 같은 유형 유저들이 참여한 배틀 중 인기 점수순 (Score = V*1.0 + C*1.5 + Vw*0.2)
        List<Battle> sameBattles = findBattles(sameTypeUserIds, excludeBattleIds, SAME_TYPE_COUNT);

        // 앞에서 고른 배틀은 반대 유형 조회에서 다시 나오지 않게 뺀다
        sameBattles.forEach(battle -> excludeBattleIds.add(battle.getId()));
        List<Battle> oppositeBattles = findBattles(oppositeTypeUserIds, excludeBattleIds, OPPOSITE_TYPE_COUNT);

        List<Battle> result = new ArrayList<>();
        result.addAll(sameBattles);
        result.addAll(oppositeBattles);
        result.addAll(fillWithParticipatedBattles(battleId, result));

        return new RecommendationListResponse(toItems(result), null, false);
    }

    /**
     * 공용 인기 후보에서 DB 경로와 같은 규칙으로 고른다.
     * 참여하지 않은 배틀을 인기순으로 먼저 넣고, 모자라면 참여한 배틀을 인기순으로 채운다. 보고 있는 배틀은 뺀다.
     * 후보가 개수 제한에 걸렸는데 참여하지 않은 배틀이 모자라면, 캐시 밖에 더 있을 수 있어 DB 경로로 넘긴다.
     */
    private Optional<List<RecommendationListResponse.Item>> pickFromPopularCandidates(Long battleId, Set<Long> participated) {
        PopularBattleCache.Candidates candidates = popularBattleCache.getOrLoad(this::loadPopularCandidates);
        List<RecommendationListResponse.Item> ranked = candidates.items().stream()
                .filter(item -> !item.battleId().equals(battleId))
                .toList();

        List<RecommendationListResponse.Item> result = new ArrayList<>(ranked.stream()
                .filter(item -> !participated.contains(item.battleId()))
                .limit(TOTAL_COUNT)
                .toList());
        if (result.size() < TOTAL_COUNT && candidates.truncated()) {
            return Optional.empty();
        }
        ranked.stream()
                .filter(item -> participated.contains(item.battleId()))
                .limit(TOTAL_COUNT - result.size())
                .forEach(result::add);
        return Optional.of(result);
    }

    private PopularBattleCache.Candidates loadPopularCandidates() {
        List<Battle> battles = battleService.getPopularBattles(POPULAR_CANDIDATE_LIMIT + 1);
        boolean truncated = battles.size() > POPULAR_CANDIDATE_LIMIT;
        List<Battle> kept = truncated ? battles.subList(0, POPULAR_CANDIDATE_LIMIT) : battles;
        return new PopularBattleCache.Candidates(toItems(kept), truncated);
    }

    /**
     * 참여하지 않은 배틀이 모자라 5개가 안 되면, 이미 참여한 배틀까지 넣어 인기순으로 채운다.
     * 지금 보고 있는 배틀과 앞에서 고른 배틀은 제외한다.
     */
    private List<Battle> fillWithParticipatedBattles(Long battleId, List<Battle> picked) {
        int remaining = TOTAL_COUNT - picked.size();
        if (remaining <= 0) {
            return List.of();
        }
        List<Long> excludeBattleIds = new ArrayList<>();
        excludeBattleIds.add(battleId);
        picked.forEach(battle -> excludeBattleIds.add(battle.getId()));
        return battleRepository.findPopularBattlesExcluding(excludeBattleIds, PageRequest.of(0, remaining));
    }

    /**
     * 해당 유형 유저들이 참여한 배틀 중 인기 점수순으로 고른다.
     * 철학자 유형 로직이 아직 없어 후보가 비면 전체 인기 배틀로 대신한다.
     */
    private List<Battle> findBattles(List<Long> typeUserIds, List<Long> excludeBattleIds, int count) {
        List<Long> candidateIds = typeUserIds.isEmpty()
                ? List.of()
                : battleVoteRepository.findParticipatedBattleIdsByUserIds(typeUserIds);
        PageRequest page = PageRequest.of(0, count);
        return new ArrayList<>(candidateIds.isEmpty()
                ? battleRepository.findPopularBattlesExcluding(excludeBattleIds, page)
                : battleRepository.findRecommendedBattles(candidateIds, excludeBattleIds, page));
    }

    /** 추천 배틀들의 선택지·카테고리 태그를 한 번씩만 조회해 응답으로 만든다 */
    private List<RecommendationListResponse.Item> toItems(List<Battle> battles) {
        if (battles.isEmpty()) {
            return List.of();
        }
        Map<Long, List<BattleOption>> optionsByBattleId = battleOptionRepository.findByBattleIn(battles).stream()
                .collect(Collectors.groupingBy(option -> option.getBattle().getId()));
        Map<Long, List<BattleTag>> tagsByBattleId = battleTagRepository.findByBattleIn(battles).stream()
                .collect(Collectors.groupingBy(battleTag -> battleTag.getBattle().getId()));

        return battles.stream()
                .map(battle -> toItem(
                        battle,
                        optionsByBattleId.getOrDefault(battle.getId(), List.of()),
                        tagsByBattleId.getOrDefault(battle.getId(), List.of())))
                .toList();
    }

    private RecommendationListResponse.Item toItem(Battle battle, List<BattleOption> options, List<BattleTag> battleTags) {
        List<RecommendationListResponse.OptionSummary> optionSummaries = options.stream()
                .map(opt -> new RecommendationListResponse.OptionSummary(
                        opt.getId(),
                        opt.getTitle(),
                        opt.getStance(),
                        opt.getRepresentative(),
                        urlProvider.getImageUrl(
                                FileCategory.PHILOSOPHER,
                                PhilosopherType.resolveImageKey(opt.getRepresentative())
                        )
                ))
                .toList();

        List<RecommendationListResponse.TagSummary> tagSummaries = battleTags.stream()
                .map(BattleTag::getTag)
                .filter(tag -> tag.getType() == TagType.CATEGORY)
                .map(tag -> new RecommendationListResponse.TagSummary(tag.getId(), tag.getName()))
                .toList();

        return new RecommendationListResponse.Item(
                battle.getId(),
                battle.getTitle(),
                battle.getSummary(),
                battle.getAudioDuration(),
                battle.getViewCount(),
                tagSummaries,
                battle.getTotalParticipantsCount(),
                optionSummaries
        );
    }

    /**
     * TODO: 철학자 유형별 유저 ID 조회 구현 필요
     * - 사후투표 시 BattleOptionTag(PHILOSOPHER 타입) 기반으로 유저별 철학자 점수 누적 테이블 구현 후 대체
     * - 현재는 빈 리스트 반환
     */
    private List<Long> findUserIdsByPhilosopherType(PhilosopherType type) {
        return List.of();
    }
}
