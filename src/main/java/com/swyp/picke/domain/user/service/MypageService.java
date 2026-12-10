package com.swyp.picke.domain.user.service;

import com.swyp.picke.domain.battle.entity.Battle;
import com.swyp.picke.domain.battle.entity.BattleOption;
import com.swyp.picke.domain.battle.service.BattleQueryService;
import com.swyp.picke.domain.battle.util.BattleOptionDisplay;
import com.swyp.picke.domain.perspective.entity.Perspective;
import com.swyp.picke.domain.perspective.entity.PerspectiveComment;
import com.swyp.picke.domain.perspective.entity.PerspectiveLike;
import com.swyp.picke.domain.perspective.service.PerspectiveQueryService;
import com.swyp.picke.domain.user.dto.request.UpdateNotificationSettingsRequest;
import com.swyp.picke.domain.user.dto.response.*;
import com.swyp.picke.domain.user.entity.CreditHistory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import com.swyp.picke.domain.user.enums.ActivityType;
import com.swyp.picke.domain.user.enums.CharacterType;
import com.swyp.picke.domain.user.enums.PhilosopherType;
import com.swyp.picke.domain.user.enums.TierCode;
import com.swyp.picke.domain.user.entity.User;
import com.swyp.picke.domain.user.entity.UserPhilosopherResult;
import com.swyp.picke.domain.user.entity.UserProfile;
import com.swyp.picke.domain.user.enums.ValueAxis;
import com.swyp.picke.domain.user.repository.UserPhilosopherResultRepository;
import com.swyp.picke.domain.user.service.philosopher.PhilosopherFeature;
import com.swyp.picke.domain.user.service.philosopher.PhilosopherResultService;
import com.swyp.picke.domain.user.service.philosopher.PhilosopherScoreCalculator.AxisCount;
import com.swyp.picke.domain.user.entity.UserSettings;
import com.swyp.picke.domain.user.enums.VoteSide;
import com.swyp.picke.domain.vote.entity.BattleVote;
import com.swyp.picke.domain.vote.service.VoteQueryService;
import com.swyp.picke.global.infra.s3.service.S3PresignedUrlService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.stream.Stream;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MypageService {

    private static final int DEFAULT_PAGE_SIZE = 20;

    private final UserService userService;
    private final CreditService creditService;
    private final VoteQueryService voteQueryService;
    private final BattleQueryService battleQueryService;
    private final PerspectiveQueryService perspectiveQueryService;
    private final S3PresignedUrlService s3PresignedUrlService;
    private final PhilosopherFeature philosopherFeature;
    private final PhilosopherResultService philosopherResultService;
    private final UserPhilosopherResultRepository userPhilosopherResultRepository;

    @Transactional
    public MypageResponse getMypage() {
        User user = userService.findCurrentUser();
        UserProfile profile = userService.findUserProfile(user.getId());

        CharacterType characterType = profile.getCharacterType();
        String characterImageUrl = resolveCharacterImageUrl(characterType);

        MypageResponse.ProfileInfo profileInfo = new MypageResponse.ProfileInfo(
                user.getUserTag(),
                profile.getNickname(),
                characterType,
                characterType != null ? characterType.getLabel() : null,
                characterImageUrl,
                profile.getMannerTemperature()
        );

        PhilosopherType philosopherType = resolvePhilosopherType(user.getId(), profile);
        MypageResponse.PhilosopherInfo philosopherInfo = philosopherType != null
                ? new MypageResponse.PhilosopherInfo(
                        philosopherType,
                        philosopherType.getLabel(),
                        philosopherType.getTypeName(),
                        philosopherType.getDescription(),
                        s3PresignedUrlService.generatePresignedUrl(
                                PhilosopherType.resolveImageKey(philosopherType.getLabel())
                        ))
                : null;

        int currentPoint = creditService.getTotalPoints(user.getId());
        TierCode tierCode = TierCode.fromPoints(currentPoint);
        MypageResponse.TierInfo tierInfo = new MypageResponse.TierInfo(
                tierCode,
                tierCode.getLabel(),
                currentPoint
        );

        return new MypageResponse(profileInfo, philosopherInfo, tierInfo);
    }

    public RecapResponse getRecap() {
        User user = userService.findCurrentUser();
        return findRecapByUserId(user.getId());
    }

    public RecapResponse findRecapByUserId(Long userId) {
        UserProfile profile = userService.findUserProfile(userId);
        PhilosopherType philosopherType = profile.getPhilosopherType();
        if (philosopherType == null) {
            return null;
        }

        RecapResponse.PhilosopherCard myCard = toPhilosopherCard(philosopherType);
        RecapResponse.PhilosopherCard bestMatchCard = toPhilosopherCard(philosopherType.getBestMatch());
        RecapResponse.PhilosopherCard worstMatchCard = toPhilosopherCard(philosopherType.getWorstMatch());

        RecapResponse.Scores scores = philosopherFeature.isDynamicEnabled()
                ? personalScores(userId)
                : new RecapResponse.Scores(
                        philosopherType.getPrinciple(),
                        philosopherType.getReason(),
                        philosopherType.getIndividual(),
                        philosopherType.getChange(),
                        philosopherType.getInner(),
                        philosopherType.getIdeal()
                );

        RecapResponse.PreferenceReport preferenceReport = buildPreferenceReport(userId);

        return new RecapResponse(myCard, bestMatchCard, worstMatchCard, scores, preferenceReport);
    }

    /**
     * 개인 성향 그래프 (PRD v1.1). 필드·범위(0~100 정수)는 기존과 같고 값만 개인 결과로 바뀐다.
     * 축 기록이 없으면 50. 저장된 결과가 없으면(전환 전 사용자 등) 저장 없이 계산만 한다.
     */
    private RecapResponse.Scores personalScores(Long userId) {
        Map<ValueAxis, AxisCount> axes = userPhilosopherResultRepository.findByUserId(userId)
                .map(UserPhilosopherResult::axes)
                .orElseGet(() -> philosopherResultService.calculate(userId).axes());
        return new RecapResponse.Scores(
                percent(axes.get(ValueAxis.PRINCIPLE)),
                percent(axes.get(ValueAxis.REASON)),
                percent(axes.get(ValueAxis.INDIVIDUAL)),
                percent(axes.get(ValueAxis.CHANGE)),
                percent(axes.get(ValueAxis.INNER)),
                percent(axes.get(ValueAxis.IDEAL))
        );
    }

    private static int percent(AxisCount count) {
        Double ratio = count.ratio();
        return ratio == null ? 50 : (int) Math.round(ratio);
    }

    private RecapResponse.PreferenceReport buildPreferenceReport(Long userId) {
        long totalParticipation = voteQueryService.countTotalParticipation(userId);
        long opinionChanges = voteQueryService.countOpinionChanges(userId);
        int battleWinRate = voteQueryService.calculateBattleWinRate(userId);

        List<Long> battleIds = voteQueryService.findParticipatedBattleIds(userId);
        Map<String, Long> topTags = battleQueryService.getTopTagsByBattleIds(battleIds, 4);

        List<RecapResponse.FavoriteTopic> favoriteTopics = new ArrayList<>();
        int rank = 1;
        for (Map.Entry<String, Long> entry : topTags.entrySet()) {
            favoriteTopics.add(new RecapResponse.FavoriteTopic(rank++, entry.getKey(), entry.getValue().intValue()));
        }

        return new RecapResponse.PreferenceReport(
                (int) totalParticipation,
                (int) opinionChanges,
                battleWinRate,
                favoriteTopics
        );
    }

    public BattleRecordListResponse getBattleRecords(Integer offset, Integer size, VoteSide voteSide) {
        User user = userService.findCurrentUser();
        int pageOffset = offset == null || offset < 0 ? 0 : offset;
        int pageSize = size == null || size <= 0 ? DEFAULT_PAGE_SIZE : size;

        List<BattleVote> votes = voteQueryService.findUserVotes(user.getId(), pageOffset, pageSize, voteSide);
        long totalCount = voteQueryService.countUserVotes(user.getId(), voteSide);

        List<Long> battleIds = votes.stream().map(v -> v.getBattle().getId()).toList();
        Map<Long, String> categoryMap = battleQueryService.getCategoryNamesByBattleIds(battleIds); // 배틀별 카테고리명 조회

        List<BattleRecordListResponse.BattleRecordItem> items = votes.stream()
                .map(vote -> {
                    Battle battle = vote.getBattle();
                    BattleOption selectedOption = vote.getPostVoteOption();
                    VoteSide side = BattleOptionDisplay.voteSide(selectedOption);
                    String category = categoryMap.get(battle.getId());

                    return new BattleRecordListResponse.BattleRecordItem(
                            battle.getId().toString(),
                            vote.getId().toString(),
                            side,
                            category,
                            battle.getTitle(),
                            battle.getSummary(),
                            vote.getCreatedAt()
                    );
                })
                .toList();

        int nextOffset = pageOffset + pageSize;
        boolean hasNext = nextOffset < totalCount;
        return new BattleRecordListResponse(items, hasNext ? nextOffset : null, hasNext);
    }

    public ContentActivityListResponse getContentActivities(Integer offset, Integer size, ActivityType activityType) {
        User user = userService.findCurrentUser();
        int pageOffset = offset == null || offset < 0 ? 0 : offset;
        int pageSize = size == null || size <= 0 ? DEFAULT_PAGE_SIZE : size;

        if (activityType == ActivityType.LIKE) {
            return buildLikeActivities(user, pageOffset, pageSize);
        }
        return buildCommentActivities(user, pageOffset, pageSize);
    }

    private ContentActivityListResponse buildCommentActivities(User user, int pageOffset, int pageSize) {
        int limit = pageOffset + pageSize;

        List<PerspectiveComment> comments = perspectiveQueryService.findUserComments(user.getId(), limit);
        List<Perspective> myPerspectives = perspectiveQueryService.findUserPerspectives(user.getId(), limit);

        // 댓글·관점 활동의 작성자는 모두 나 자신이라 한 번만 조회한다
        UserProfile profile = userService.findUserProfile(user.getId());
        String myCharacterImageUrl = resolveCharacterImageUrl(profile.getCharacterType());
        UserSummary me = new UserSummary(user.getUserTag(), profile.getNickname(),
                profile.getCharacterType() != null ? profile.getCharacterType().name() : null);

        List<Perspective> lookupTargets = new ArrayList<>(comments.stream().map(PerspectiveComment::getPerspective).toList());
        lookupTargets.addAll(myPerspectives);
        Map<Long, Battle> battleMap = loadBattles(lookupTargets);
        Map<Long, BattleOption> optionMap = loadOptions(lookupTargets);
        List<Long> commentedBattleIds = comments.stream()
                .map(comment -> comment.getPerspective().getBattle().getId())
                .distinct()
                .toList();
        Map<Long, BattleOption> commentOptionMap = voteQueryService.findPostVoteOptionsByBattleIds(
                user.getId(), commentedBattleIds);

        Stream<ContentActivityListResponse.ContentActivityItem> commentItems = comments.stream()
                .map(comment -> {
                    Perspective p = comment.getPerspective();
                    return toActivityItem(comment.getId().toString(), ActivityType.COMMENT, p,
                            me,
                            battleMap.get(p.getBattle().getId()), commentOptionMap.get(p.getBattle().getId()),
                            comment.getContent(), comment.getLikeCount(), comment.getCreatedAt(), myCharacterImageUrl);
                });

        Stream<ContentActivityListResponse.ContentActivityItem> perspectiveItems = myPerspectives.stream()
                .map(p -> toActivityItem(p.getId().toString(), ActivityType.PERSPECTIVE, p,
                        me,
                        battleMap.get(p.getBattle().getId()), optionMap.get(p.getOption().getId()),
                        p.getContent(), p.getLikeCount(), p.getCreatedAt(), myCharacterImageUrl));

        List<ContentActivityListResponse.ContentActivityItem> items = Stream.concat(commentItems, perspectiveItems)
                .sorted(Comparator.comparing(ContentActivityListResponse.ContentActivityItem::createdAt).reversed())
                .skip(pageOffset)
                .limit(pageSize)
                .toList();

        long totalCount = perspectiveQueryService.countUserComments(user.getId())
                + perspectiveQueryService.countUserPerspectives(user.getId());
        int nextOffset = pageOffset + pageSize;
        boolean hasNext = nextOffset < totalCount;
        return new ContentActivityListResponse(items, hasNext ? nextOffset : null, hasNext);
    }

    private ContentActivityListResponse buildLikeActivities(User user, int pageOffset, int pageSize) {
        List<PerspectiveLike> likes = perspectiveQueryService.findUserLikes(user.getId(), pageOffset, pageSize);
        long totalCount = perspectiveQueryService.countUserLikes(user.getId());

        List<Perspective> perspectives = likes.stream().map(PerspectiveLike::getPerspective).toList();
        Map<Long, Battle> battleMap = loadBattles(perspectives);
        Map<Long, BattleOption> optionMap = loadOptions(perspectives);
        // 좋아요한 관점의 작성자는 한 번에 조회한다
        Map<Long, UserSummary> authors = userService.findSummariesByIds(
                perspectives.stream().map(p -> p.getUser().getId()).toList());
        Map<String, String> characterImageUrls = new HashMap<>();

        List<ContentActivityListResponse.ContentActivityItem> items = likes.stream()
                .map(like -> {
                    Perspective p = like.getPerspective();
                    UserSummary perspectiveAuthor = authors.get(p.getUser().getId());
                    String authorCharacterImageUrl = perspectiveAuthor.characterType() == null
                            ? null
                            : characterImageUrls.computeIfAbsent(perspectiveAuthor.characterType(), this::resolveCharacterImageUrl);
                    return toActivityItem(like.getId().toString(), ActivityType.LIKE, p,
                            perspectiveAuthor,
                            battleMap.get(p.getBattle().getId()), optionMap.get(p.getOption().getId()),
                            p.getContent(), p.getLikeCount(), like.getCreatedAt(), authorCharacterImageUrl);
                })
                .toList();

        int nextOffset = pageOffset + pageSize;
        boolean hasNext = nextOffset < totalCount;
        return new ContentActivityListResponse(items, hasNext ? nextOffset : null, hasNext);
    }

    private ContentActivityListResponse.ContentActivityItem toActivityItem(
            String activityId, ActivityType activityType, Perspective perspective,
            UserSummary author,
            Battle battle, BattleOption option, String content, int likeCount, LocalDateTime createdAt,
            String characterImageUrl) {

        ContentActivityListResponse.AuthorInfo authorInfo = new ContentActivityListResponse.AuthorInfo(
                author.userTag(),
                author.nickname(),
                author.characterType() != null ? CharacterType.from(author.characterType()) : null,
                characterImageUrl
        );

        VoteSide voteSide = BattleOptionDisplay.voteSide(option);
        String optionTitle = BattleOptionDisplay.opinion(option);

        return new ContentActivityListResponse.ContentActivityItem(
                activityId, activityType,
                perspective.getId().toString(),
                perspective.getBattle().getId().toString(),
                battle != null ? battle.getTitle() : null,
                authorInfo,
                voteSide,
                optionTitle,
                content,
                likeCount,
                createdAt
        );
    }

    private Map<Long, Battle> loadBattles(List<Perspective> perspectives) {
        List<Long> battleIds = perspectives.stream().map(p -> p.getBattle().getId()).distinct().toList();
        return battleQueryService.findBattlesByIds(battleIds);
    }

    private Map<Long, BattleOption> loadOptions(List<Perspective> perspectives) {
        List<Long> optionIds = perspectives.stream().map(p -> p.getOption().getId()).distinct().toList();
        return battleQueryService.findOptionsByIds(optionIds);
    }

    public CreditHistoryListResponse getCreditHistory(Integer offset, Integer size) {
        User user = userService.findCurrentUser();
        int pageOffset = offset == null || offset < 0 ? 0 : offset;
        int pageSize = size == null || size <= 0 ? DEFAULT_PAGE_SIZE : size;

        Pageable pageable = PageRequest.of(pageOffset / pageSize, pageSize);
        Page<CreditHistory> page = creditService.getHistory(user.getId(), pageable);

        List<CreditHistoryListResponse.CreditHistoryItem> items = page.getContent().stream()
                .map(h -> new CreditHistoryListResponse.CreditHistoryItem(
                        h.getId(),
                        h.getCreditType(),
                        h.getAmount(),
                        h.getReferenceId(),
                        h.getCreatedAt()
                ))
                .toList();

        int nextOffset = pageOffset + pageSize;
        boolean hasNext = nextOffset < page.getTotalElements();
        return new CreditHistoryListResponse(items, hasNext ? nextOffset : null, hasNext);
    }

    public NotificationSettingsResponse getNotificationSettings() {
        User user = userService.findCurrentUser();
        UserSettings settings = userService.findUserSettings(user.getId());
        return toNotificationSettingsResponse(settings);
    }

    @Transactional
    public NotificationSettingsResponse updateNotificationSettings(UpdateNotificationSettingsRequest request) {
        User user = userService.findCurrentUser();
        UserSettings settings = userService.findUserSettings(user.getId());
        settings.update(
                request.newBattleEnabled(),
                request.battleResultEnabled(),
                request.commentReplyEnabled(),
                request.newCommentEnabled(),
                request.contentLikeEnabled(),
                request.marketingEventEnabled()
        );
        return toNotificationSettingsResponse(settings);
    }

    private static final int PHILOSOPHER_CALC_THRESHOLD = 5;

    private PhilosopherType resolvePhilosopherType(Long userId, UserProfile profile) {
        // 유동화가 켜지면 유형은 사후투표마다 PhilosopherResultService 가 정한다. 여기서 처음 5개로 정하지 않는다
        if (philosopherFeature.isDynamicEnabled() || profile.getPhilosopherType() != null) {
            return profile.getPhilosopherType();
        }

        long totalVotes = voteQueryService.countTotalParticipation(userId);
        if (totalVotes < PHILOSOPHER_CALC_THRESHOLD) {
            return null;
        }

        List<Long> optionIds = voteQueryService.findFirstNVotedOptionIds(userId, PHILOSOPHER_CALC_THRESHOLD);

        // 처음 투표한 배틀들에 철학자 태그가 없으면 계산할 수 없다. 마이페이지 전체를 막지 않고 '아직 유형 없음'으로 둔다
        PhilosopherType type = battleQueryService.getTopPhilosopherTagNameFromOptions(optionIds)
                .map(PhilosopherType::fromLabel)
                .orElse(null);
        if (type == null) {
            log.warn("[Mypage] 철학자 유형 계산 불가 - 처음 투표한 선택지에 철학자 태그 없음 userId={}", userId);
            return null;
        }
        profile.updatePhilosopherType(type);
        return type;
    }

    private RecapResponse.PhilosopherCard toPhilosopherCard(PhilosopherType type) {
        return new RecapResponse.PhilosopherCard(
                type,
                type.getLabel(),
                type.getTypeName(),
                type.getDescription(),
                type.getKeywordTags(),
                s3PresignedUrlService.generatePresignedUrl(
                        PhilosopherType.resolveImageKey(type.getLabel())
                )
        );
    }

    private NotificationSettingsResponse toNotificationSettingsResponse(UserSettings settings) {
        return new NotificationSettingsResponse(
                settings.isNewBattleEnabled(), settings.isBattleResultEnabled(),
                settings.isCommentReplyEnabled(), settings.isNewCommentEnabled(),
                settings.isContentLikeEnabled(), settings.isMarketingEventEnabled()
        );
    }

    private String resolveCharacterImageUrl(CharacterType characterType) {
        String imageKey = CharacterType.resolveImageKey(characterType);
        return imageKey != null ? s3PresignedUrlService.generatePresignedUrl(imageKey) : null;
    }

    private String resolveCharacterImageUrl(String characterType) {
        if (characterType == null || characterType.isBlank()) {
            return null;
        }
        String imageKey = CharacterType.resolveImageKey(characterType);
        return s3PresignedUrlService.generatePresignedUrl(imageKey);
    }
}


