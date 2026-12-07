package com.swyp.picke.domain.perspective.service;

import com.swyp.picke.domain.battle.entity.Battle;
import com.swyp.picke.domain.battle.entity.BattleOption;
import com.swyp.picke.domain.battle.enums.BattleOptionLabel;
import com.swyp.picke.domain.battle.enums.BattleStatus;
import com.swyp.picke.domain.battle.service.BattleService;
import com.swyp.picke.domain.perspective.dto.request.CreatePerspectiveRequest;
import com.swyp.picke.domain.perspective.dto.response.CreatePerspectiveResponse;
import com.swyp.picke.domain.perspective.dto.response.MyPerspectiveResponse;
import com.swyp.picke.domain.perspective.dto.response.PerspectiveDetailResponse;
import com.swyp.picke.domain.perspective.dto.response.PerspectiveListResponse;
import com.swyp.picke.domain.perspective.entity.Perspective;
import com.swyp.picke.domain.perspective.repository.PerspectiveCommentRepository;
import com.swyp.picke.domain.perspective.repository.PerspectiveLikeRepository;
import com.swyp.picke.domain.perspective.repository.PerspectiveRepository;
import com.swyp.picke.domain.user.dto.response.UserSummary;
import com.swyp.picke.domain.user.entity.User;
import com.swyp.picke.domain.user.enums.UserRole;
import com.swyp.picke.domain.user.enums.UserStatus;
import com.swyp.picke.domain.user.repository.UserRepository;
import com.swyp.picke.domain.user.service.UserService;
import com.swyp.picke.domain.vote.service.BattleVoteService;
import com.swyp.picke.global.infra.s3.service.S3PresignedUrlService;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import com.swyp.picke.domain.classroom.service.ClassDisplayNameResolver;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PerspectiveServiceTest {

    @Mock
    private PerspectiveRepository perspectiveRepository;

    @Mock
    private PerspectiveCommentRepository perspectiveCommentRepository;

    @Mock
    private PerspectiveLikeRepository perspectiveLikeRepository;

    @Mock
    private BattleService battleService;

    @Mock
    private BattleVoteService battleVoteService;

    @Mock
    private UserService userQueryService;

    @Mock
    private UserRepository userRepository;

    @Mock
    private AiPerspectiveModerationService aiPerspectiveModerationService;

    @Mock
    private S3PresignedUrlService s3PresignedUrlService;

    // 일반 배틀(classroom null)은 저장소를 건드리지 않으므로 실제 구현을 쓴다
    @org.mockito.Spy
    private ClassDisplayNameResolver classDisplayNameResolver = new ClassDisplayNameResolver(
            org.mockito.Mockito.mock(com.swyp.picke.domain.classroom.repository.ClassMemberRepository.class));

    @InjectMocks
    private PerspectiveService perspectiveService;

    @Test
    @DisplayName("관점 상세 응답의 옵션 label은 A/B 대신 의견 문구를 반환한다")
    void getPerspectiveDetail_returns_option_opinion_as_label() {
        User user = user(1L);
        BattleOption option = option(10L, battle(100L), BattleOptionLabel.A, "예술이 아니다");
        Perspective perspective = Perspective.builder()
                .battle(option.getBattle())
                .user(user)
                .option(option)
                .content("관점 내용")
                .build();
        perspective.publish();
        ReflectionTestUtils.setField(perspective, "id", 1000L);

        when(perspectiveRepository.findById(1000L)).thenReturn(Optional.of(perspective));
        when(userQueryService.findSummaryById(1L)).thenReturn(new UserSummary("user-1", "nick", "OWL"));
        when(s3PresignedUrlService.generatePresignedUrl(anyString())).thenReturn("character-url");
        when(perspectiveLikeRepository.existsByPerspectiveAndUserId(perspective, 1L)).thenReturn(false);

        PerspectiveDetailResponse response = perspectiveService.getPerspectiveDetail(1000L, 1L);

        assertThat(response.option().label()).isEqualTo("예술이 아니다");
        assertThat(response.option().title()).isEqualTo("예술이 아니다");
    }

    @Test
    @DisplayName("이미 관점을 남긴 배틀에도 새 관점을 추가로 등록할 수 있다")
    void createPerspective_allows_multiple_perspectives_for_same_user_and_battle() {
        Battle battle = battle(100L);
        User user = user(1L);
        BattleOption option = option(10L, battle, BattleOptionLabel.A, "예술이다");

        when(battleService.findById(100L)).thenReturn(battle);
        when(userRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(user));
        when(battleVoteService.findPostVoteOptionId(100L, 1L, null)).thenReturn(10L);
        when(battleService.findOptionById(10L)).thenReturn(option);
        when(perspectiveRepository.save(org.mockito.ArgumentMatchers.any(Perspective.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        CreatePerspectiveResponse response = perspectiveService.createPerspective(
                100L, 1L, new CreatePerspectiveRequest("두 번째 관점"));

        assertThat(response).isNotNull();
        org.mockito.Mockito.verify(perspectiveRepository).save(org.mockito.ArgumentMatchers.any(Perspective.class));
    }

    @Test
    @DisplayName("내 관점 조회는 한 배틀에 남긴 여러 관점을 목록으로 반환한다")
    void getMyPerspective_returns_multiple_perspectives_as_list() {
        Battle battle = battle(100L);
        User user = user(1L);
        BattleOption option = option(10L, battle, BattleOptionLabel.A, "예술이다");

        Perspective first = Perspective.builder().battle(battle).user(user).option(option).content("첫 번째").build();
        first.publish();
        ReflectionTestUtils.setField(first, "id", 1L);

        Perspective second = Perspective.builder().battle(battle).user(user).option(option).content("두 번째").build();
        second.publish();
        ReflectionTestUtils.setField(second, "id", 2L);

        when(battleService.findById(100L)).thenReturn(battle);
        when(perspectiveRepository.findByBattleIdAndUserIdAndClassroomOrderByCreatedAtDesc(100L, 1L, null))
                .thenReturn(List.of(second, first));
        when(userQueryService.findSummaryById(1L)).thenReturn(new UserSummary("user-1", "nick", "OWL"));
        when(s3PresignedUrlService.generatePresignedUrl(anyString())).thenReturn("character-url");

        List<MyPerspectiveResponse> responses = perspectiveService.getMyPerspective(100L, 1L);

        assertThat(responses).hasSize(2);
        assertThat(responses).extracting(MyPerspectiveResponse::perspectiveId).containsExactly(2L, 1L);
    }

    @Test
    @DisplayName("관점 목록은 작성자와 좋아요 여부를 항목마다 조회하지 않고 한 번에 가져온다")
    void getPerspectives_loads_authors_and_likes_in_batch() {
        Battle battle = battle(100L);
        BattleOption option = option(10L, battle, BattleOptionLabel.A, "예술이다");
        User author1 = user(1L);
        User author2 = user(2L);

        Perspective first = Perspective.builder().battle(battle).user(author1).option(option).content("첫 번째").build();
        ReflectionTestUtils.setField(first, "id", 11L);
        ReflectionTestUtils.setField(first, "createdAt", java.time.LocalDateTime.now());
        Perspective second = Perspective.builder().battle(battle).user(author2).option(option).content("두 번째").build();
        ReflectionTestUtils.setField(second, "id", 12L);
        ReflectionTestUtils.setField(second, "createdAt", java.time.LocalDateTime.now().minusMinutes(1));

        when(battleService.findById(100L)).thenReturn(battle);
        when(perspectiveRepository.findByBattleIdAndClassroomAndStatusOrderByCreatedAtDesc(
                org.mockito.ArgumentMatchers.eq(100L), org.mockito.ArgumentMatchers.isNull(),
                org.mockito.ArgumentMatchers.eq(com.swyp.picke.domain.perspective.enums.PerspectiveStatus.PUBLISHED),
                org.mockito.ArgumentMatchers.any()))
                .thenReturn(List.of(first, second));
        when(userQueryService.findSummariesByIds(List.of(1L, 2L))).thenReturn(Map.of(
                1L, new UserSummary("user-1", "하나", "OWL"),
                2L, new UserSummary("user-2", "둘", "OWL")));
        when(perspectiveLikeRepository.findLikedPerspectiveIds(1L, List.of(11L, 12L))).thenReturn(List.of(12L));
        when(s3PresignedUrlService.generatePresignedUrl(anyString())).thenReturn("character-url");

        PerspectiveListResponse response = perspectiveService.getPerspectives(100L, 1L, null, null, null, null);

        assertThat(response.items()).hasSize(2);
        assertThat(response.items().get(0).user().nickname()).isEqualTo("하나");
        assertThat(response.items().get(0).isLiked()).isFalse();
        assertThat(response.items().get(0).isMyPerspective()).isTrue();
        assertThat(response.items().get(1).user().nickname()).isEqualTo("둘");
        assertThat(response.items().get(1).isLiked()).isTrue();
        assertThat(response.items().get(1).user().characterImageUrl()).isEqualTo("character-url");
        org.mockito.Mockito.verify(userQueryService, org.mockito.Mockito.never()).findSummaryById(org.mockito.ArgumentMatchers.any());
        org.mockito.Mockito.verify(perspectiveLikeRepository, org.mockito.Mockito.never())
                .existsByPerspectiveAndUserId(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        // 같은 캐릭터는 presigned URL 을 한 번만 만든다
        org.mockito.Mockito.verify(s3PresignedUrlService, org.mockito.Mockito.times(1)).generatePresignedUrl(anyString());
    }

    private Battle battle(Long id) {
        Battle battle = Battle.builder()
                .title("battle")
                .summary("summary")
                .targetDate(LocalDate.now())
                .status(BattleStatus.PUBLISHED)
                .build();
        ReflectionTestUtils.setField(battle, "id", id);
        return battle;
    }

    private BattleOption option(Long id, Battle battle, BattleOptionLabel label, String title) {
        BattleOption option = BattleOption.builder()
                .battle(battle)
                .title(title)
                .stance("stance")
                .displayOrder(label == BattleOptionLabel.A ? 1 : 2)
                .build();
        ReflectionTestUtils.setField(option, "id", id);
        return option;
    }

    private User user(Long id) {
        User user = User.builder()
                .userTag("user-" + id)
                .nickname("nick")
                .role(UserRole.USER)
                .status(UserStatus.ACTIVE)
                .build();
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }
}
