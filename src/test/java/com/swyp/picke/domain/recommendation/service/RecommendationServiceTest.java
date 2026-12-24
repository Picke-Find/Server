package com.swyp.picke.domain.recommendation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.swyp.picke.domain.battle.entity.Battle;
import com.swyp.picke.domain.battle.entity.BattleOption;
import com.swyp.picke.domain.battle.entity.BattleTag;
import com.swyp.picke.domain.battle.enums.BattleCreatorType;
import com.swyp.picke.domain.battle.enums.BattleStatus;
import com.swyp.picke.domain.battle.repository.BattleOptionRepository;
import com.swyp.picke.domain.battle.repository.BattleRepository;
import com.swyp.picke.domain.battle.repository.BattleTagRepository;
import com.swyp.picke.domain.battle.service.BattleService;
import com.swyp.picke.domain.recommendation.dto.response.RecommendationListResponse;
import com.swyp.picke.domain.tag.entity.Tag;
import com.swyp.picke.domain.tag.enums.TagType;
import com.swyp.picke.domain.user.enums.PhilosopherType;
import com.swyp.picke.domain.user.service.UserService;
import com.swyp.picke.domain.vote.repository.BattleVoteRepository;
import com.swyp.picke.global.infra.redis.RedisJsonCache;
import com.swyp.picke.global.infra.s3.util.ResourceUrlProvider;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.LongStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class RecommendationServiceTest {

    @Mock private BattleService battleService;
    @Mock private BattleRepository battleRepository;
    @Mock private BattleOptionRepository battleOptionRepository;
    @Mock private BattleTagRepository battleTagRepository;
    @Mock private BattleVoteRepository battleVoteRepository;
    @Mock private UserService userService;
    @Mock private ResourceUrlProvider urlProvider;
    @Mock private RedisJsonCache redisJsonCache;

    private RecommendationService recommendationService;

    @BeforeEach
    void setUp() {
        // 캐시는 기본으로 비어 있어 매번 DB 에서 후보를 읽는다
        org.mockito.Mockito.lenient().when(redisJsonCache.get(PopularBattleCache.KEY, PopularBattleCache.Candidates.class))
                .thenReturn(Optional.empty());
        recommendationService = new RecommendationService(battleService, battleRepository, battleOptionRepository,
                battleTagRepository, battleVoteRepository, userService, urlProvider,
                new PopularBattleCache(redisJsonCache, Duration.ofMinutes(3)));
    }

    /** 인기 점수순으로 정렬돼 있다고 가정한 배틀 10~16 */
    private final List<Battle> popular = LongStream.rangeClosed(10, 16).mapToObj(this::battle).toList();
    private int popularLimit = 7;

    @Test
    void 같은_유형과_반대_유형_추천에_같은_배틀이_두_번_나오지_않고_보고_있는_배틀과_참여한_배틀은_빠진다() {
        Long currentBattleId = 10L;
        givenCommon(currentBattleId, List.of(11L));

        RecommendationListResponse response = recommendationService.getInterestingBattles(currentBattleId, 1L);

        assertThat(response.items()).extracting(RecommendationListResponse.Item::battleId)
                .containsExactly(12L, 13L, 14L, 15L, 16L);
    }

    @Test
    void 참여하지_않은_배틀이_모자라면_참여한_배틀로_5개를_채운다() {
        Long currentBattleId = 10L;
        // 11~14 에 참여했다 → 참여 안 한 배틀은 15, 16 두 개뿐
        givenCommon(currentBattleId, List.of(11L, 12L, 13L, 14L));

        RecommendationListResponse response = recommendationService.getInterestingBattles(currentBattleId, 1L);

        // 참여 안 한 배틀이 먼저, 모자란 3개는 참여한 배틀 중 인기순. 보고 있는 배틀 10 은 빠진다
        assertThat(response.items()).extracting(RecommendationListResponse.Item::battleId)
                .containsExactly(15L, 16L, 11L, 12L, 13L);
    }

    @Test
    void 전체_배틀이_5개보다_적으면_있는_만큼만_보낸다() {
        givenCommon(10L, List.of(11L, 12L, 13L, 14L, 15L, 16L));
        popularLimit = 3; // 배틀 10, 11, 12 만 있음

        RecommendationListResponse response = recommendationService.getInterestingBattles(10L, 1L);

        assertThat(response.items()).extracting(RecommendationListResponse.Item::battleId)
                .containsExactly(11L, 12L);
    }

    @Test
    void 선택지와_태그는_추천_배틀_수와_상관없이_한_번씩만_조회한다() {
        givenCommon(10L, List.of());
        Battle first = popular.get(1); // 11
        Tag category = tag(100L, "철학", TagType.CATEGORY);
        Tag philosopher = tag(101L, "칸트", TagType.PHILOSOPHER);
        when(battleOptionRepository.findByBattleIn(anyList())).thenReturn(List.of(
                option(first, "예술이다"), option(first, "모방이다")));
        when(battleTagRepository.findByBattleIn(anyList())).thenReturn(List.of(
                BattleTag.builder().battle(first).tag(category).build(),
                BattleTag.builder().battle(first).tag(philosopher).build()));

        RecommendationListResponse response = recommendationService.getInterestingBattles(10L, 1L);

        RecommendationListResponse.Item item = response.items().getFirst();
        assertThat(item.battleId()).isEqualTo(11L);
        assertThat(item.options()).extracting(RecommendationListResponse.OptionSummary::title)
                .containsExactly("예술이다", "모방이다");
        assertThat(item.tags()).extracting(RecommendationListResponse.TagSummary::name)
                .containsExactly("철학");
        assertThat(response.items().get(1).options()).isEmpty();

        verify(battleOptionRepository, times(1)).findByBattleIn(anyList());
        verify(battleTagRepository, times(1)).findByBattleIn(anyList());
        verify(battleOptionRepository, never()).findByBattle(any());
        verify(battleTagRepository, never()).findByBattle(any());
    }

    @Test
    void 철학자_유형이_없으면_소크라테스로_보지_않고_일반_추천으로_채운다() {
        givenCommon(10L, List.of(11L));
        when(userService.getPhilosopherType(1L)).thenReturn(null);

        RecommendationListResponse response = recommendationService.getInterestingBattles(10L, 1L);

        assertThat(response.items()).extracting(RecommendationListResponse.Item::battleId)
                .containsExactly(12L, 13L, 14L, 15L, 16L);
    }

    @Test
    void 인기_후보가_캐시에_있으면_배틀_선택지_태그를_다시_조회하지_않는다() {
        givenCommon(10L, List.of(11L));
        List<RecommendationListResponse.Item> cached = LongStream.rangeClosed(10, 16)
                .mapToObj(id -> new RecommendationListResponse.Item(id, "배틀 " + id, "요약", null, 0, List.of(), 0L, List.of()))
                .toList();
        when(redisJsonCache.get(PopularBattleCache.KEY, PopularBattleCache.Candidates.class))
                .thenReturn(Optional.of(new PopularBattleCache.Candidates(cached, false)));

        RecommendationListResponse response = recommendationService.getInterestingBattles(10L, 1L);

        assertThat(response.items()).extracting(RecommendationListResponse.Item::battleId)
                .containsExactly(12L, 13L, 14L, 15L, 16L);
        verify(battleService, never()).getPopularBattles(org.mockito.ArgumentMatchers.anyInt());
        verify(battleRepository, never()).findPopularBattlesExcluding(anyList(), any(Pageable.class));
        verify(battleOptionRepository, never()).findByBattleIn(anyList());
        verify(battleTagRepository, never()).findByBattleIn(anyList());
    }

    @Test
    void 캐시가_비면_인기_후보를_읽어_저장한다() {
        givenCommon(10L, List.of());

        recommendationService.getInterestingBattles(10L, 1L);

        verify(redisJsonCache).put(eq(PopularBattleCache.KEY), any(PopularBattleCache.Candidates.class), eq(Duration.ofMinutes(3)));
        verify(battleRepository, never()).findPopularBattlesExcluding(anyList(), any(Pageable.class));
    }

    @Test
    void 후보가_개수_제한에_걸렸는데_참여_안_한_배틀이_모자라면_DB_로_다시_고른다() {
        // 캐시에는 10~12 만 있고 뒤에 더 있다(truncated). 11, 12 에 참여해 캐시만으로는 1개뿐
        givenCommon(10L, List.of(11L, 12L));
        List<RecommendationListResponse.Item> cached = LongStream.rangeClosed(10, 12)
                .mapToObj(id -> new RecommendationListResponse.Item(id, "배틀 " + id, "요약", null, 0, List.of(), 0L, List.of()))
                .toList();
        when(redisJsonCache.get(PopularBattleCache.KEY, PopularBattleCache.Candidates.class))
                .thenReturn(Optional.of(new PopularBattleCache.Candidates(cached, true)));

        RecommendationListResponse response = recommendationService.getInterestingBattles(10L, 1L);

        assertThat(response.items()).extracting(RecommendationListResponse.Item::battleId)
                .containsExactly(13L, 14L, 15L, 16L, 11L);
        verify(battleRepository, org.mockito.Mockito.atLeastOnce()).findPopularBattlesExcluding(anyList(), any(Pageable.class));
    }

    /** 실제 DB 처럼 호출 시점의 제외 목록을 반영해 인기순으로 돌려준다 */
    private void givenCommon(Long currentBattleId, List<Long> participatedIds) {
        when(userService.getPhilosopherType(1L)).thenReturn(PhilosopherType.KANT);
        when(battleVoteRepository.findParticipatedBattleIdsByUserId(1L)).thenReturn(participatedIds);
        org.mockito.Mockito.lenient().when(battleService.getPopularBattles(org.mockito.ArgumentMatchers.anyInt())).thenAnswer(invocation -> {
            int limit = invocation.getArgument(0);
            return popular.stream().limit(Math.min(popularLimit, limit)).toList();
        });
        org.mockito.Mockito.lenient().when(battleRepository.findPopularBattlesExcluding(anyList(), any(Pageable.class))).thenAnswer(invocation -> {
            List<Long> exclude = new ArrayList<>(invocation.<List<Long>>getArgument(0));
            Pageable page = invocation.getArgument(1);
            return popular.stream()
                    .limit(popularLimit)
                    .filter(battle -> !exclude.contains(battle.getId()))
                    .limit(page.getPageSize())
                    .toList();
        });
        org.mockito.Mockito.lenient().when(urlProvider.getImageUrl(any(), anyString())).thenReturn("url");
        org.mockito.Mockito.lenient().when(battleService.findById(anyLong())).thenReturn(battle(currentBattleId));
    }

    private Battle battle(long id) {
        Battle battle = Battle.builder().title("배틀 " + id).summary("요약").description("설명")
                .status(BattleStatus.PUBLISHED).creatorType(BattleCreatorType.ADMIN).build();
        ReflectionTestUtils.setField(battle, "id", id);
        return battle;
    }

    private BattleOption option(Battle battle, String title) {
        return BattleOption.builder().battle(battle).title(title).stance("근거").representative("칸트").displayOrder(1).build();
    }

    private Tag tag(Long id, String name, TagType type) {
        Tag tag = Tag.builder().name(name).type(type).build();
        ReflectionTestUtils.setField(tag, "id", id);
        return tag;
    }
}
