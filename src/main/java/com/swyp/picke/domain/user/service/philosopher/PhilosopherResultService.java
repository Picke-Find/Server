package com.swyp.picke.domain.user.service.philosopher;

import com.swyp.picke.domain.battle.entity.Battle;
import com.swyp.picke.domain.battle.entity.BattleOption;
import com.swyp.picke.domain.battle.entity.BattleOptionTag;
import com.swyp.picke.domain.battle.repository.BattleOptionRepository;
import com.swyp.picke.domain.battle.repository.BattleOptionTagRepository;
import com.swyp.picke.domain.tag.entity.Tag;
import com.swyp.picke.domain.tag.enums.TagType;
import com.swyp.picke.domain.user.entity.UserPhilosopherResult;
import com.swyp.picke.domain.user.entity.UserProfile;
import com.swyp.picke.domain.user.enums.PhilosopherType;
import com.swyp.picke.domain.user.repository.UserPhilosopherResultRepository;
import com.swyp.picke.domain.user.repository.UserProfileRepository;
import com.swyp.picke.domain.user.service.philosopher.PhilosopherScoreCalculator.OptionTags;
import com.swyp.picke.domain.user.service.philosopher.PhilosopherScoreCalculator.Response;
import com.swyp.picke.domain.user.service.philosopher.PhilosopherScoreCalculator.Result;
import com.swyp.picke.domain.vote.entity.BattleVote;
import com.swyp.picke.domain.vote.repository.BattleVoteRepository;
import com.swyp.picke.global.common.exception.CustomException;
import com.swyp.picke.global.common.exception.ErrorCode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 철학자 유형·성향 그래프 계산 서비스 (PRD v1.1 7장).
 * 일반 배틀 사후투표 전체를 원본에서 다시 읽어 계산하므로, 같은 입력·버전이면 몇 번을 돌려도 결과가 같다.
 */
@Service
@RequiredArgsConstructor
public class PhilosopherResultService {

    private final BattleVoteRepository battleVoteRepository;
    private final BattleOptionRepository battleOptionRepository;
    private final BattleOptionTagRepository battleOptionTagRepository;
    private final UserProfileRepository userProfileRepository;
    private final UserPhilosopherResultRepository userPhilosopherResultRepository;

    /** 유형이 바뀌었을 때 이전·이후 유형. 처음 공개는 before 가 null, 잠금으로 바뀌면 after 가 null */
    public record TypeChange(Long userId, PhilosopherType before, PhilosopherType after) {
        public boolean changed() {
            return before != after;
        }
    }

    /** 저장하지 않고 계산만 한다 (조회·dry run 용). 기준 유형은 지금 저장된 유형 */
    @Transactional(readOnly = true)
    public Result calculate(Long userId) {
        PhilosopherType current = userProfileRepository.findByUserId(userId)
                .map(UserProfile::getPhilosopherType)
                .orElse(null);
        return PhilosopherScoreCalculator.calculate(loadResponses(userId), current);
    }

    /**
     * 다시 계산해 결과를 저장하고 화면 유형(user_profiles.philosopher_type)을 맞춘다.
     * 유효 5개 미만이면 유형을 비워 기존 잠금화면이 보이게 한다.
     */
    @Transactional
    public TypeChange recalculate(Long userId) {
        UserProfile profile = userProfileRepository.findByUserId(userId)
                .orElseThrow(() -> new CustomException(ErrorCode.USER_NOT_FOUND));
        PhilosopherType before = profile.getPhilosopherType();
        Result result = PhilosopherScoreCalculator.calculate(loadResponses(userId), before);

        LocalDateTime now = LocalDateTime.now();
        userPhilosopherResultRepository.findByUserId(userId)
                .ifPresentOrElse(
                        saved -> saved.apply(result, now),
                        () -> userPhilosopherResultRepository.save(UserPhilosopherResult.of(profile.getUser(), result, now))
                );
        profile.updatePhilosopherType(result.type());
        return new TypeChange(userId, before, result.type());
    }

    /** 사후투표 커밋 뒤(AFTER_COMMIT) 부르는 용도. 원래 트랜잭션은 이미 끝났으므로 새 트랜잭션에서 저장한다 */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public TypeChange recalculateInNewTransaction(Long userId) {
        return recalculate(userId);
    }

    private List<Response> loadResponses(Long userId) {
        List<BattleVote> votes = battleVoteRepository.findGeneralPostVotesWithOption(userId);
        if (votes.isEmpty()) {
            return List.of();
        }

        Map<Long, Battle> battles = new LinkedHashMap<>();
        for (BattleVote vote : votes) {
            Battle battle = vote.getPostVoteOption().getBattle();
            battles.putIfAbsent(battle.getId(), battle);
        }
        Map<Long, List<BattleOption>> optionsByBattle = new HashMap<>();
        for (BattleOption option : battleOptionRepository.findByBattleIn(new ArrayList<>(battles.values()))) {
            optionsByBattle.computeIfAbsent(option.getBattle().getId(), id -> new ArrayList<>()).add(option);
        }

        List<Long> optionIds = optionsByBattle.values().stream().flatMap(List::stream).map(BattleOption::getId).toList();
        Map<Long, Set<PhilosopherType>> philosophers = new HashMap<>();
        Map<Long, Set<String>> valueTags = new HashMap<>();
        for (BattleOptionTag optionTag : battleOptionTagRepository.findByBattleOptionIdIn(optionIds)) {
            Tag tag = optionTag.getTag();
            if (tag.getDeletedAt() != null) {
                continue;
            }
            Long optionId = optionTag.getBattleOption().getId();
            if (tag.getType() == TagType.PHILOSOPHER) {
                PhilosopherType philosopher = PhilosopherType.fromLabel(tag.getName());
                if (philosopher != null) {
                    philosophers.computeIfAbsent(optionId, id -> new HashSet<>()).add(philosopher);
                }
            } else if (tag.getType() == TagType.VALUE) {
                valueTags.computeIfAbsent(optionId, id -> new HashSet<>()).add(tag.getName());
            }
        }

        List<Response> responses = new ArrayList<>();
        for (BattleVote vote : votes) {
            BattleOption selected = vote.getPostVoteOption();
            List<OptionTags> others = optionsByBattle.getOrDefault(selected.getBattle().getId(), List.of()).stream()
                    .filter(option -> !option.getId().equals(selected.getId()))
                    .map(option -> new OptionTags(philosophers.get(option.getId()), valueTags.get(option.getId())))
                    .toList();
            responses.add(new Response(
                    new OptionTags(philosophers.get(selected.getId()), valueTags.get(selected.getId())),
                    others));
        }
        return responses;
    }
}
