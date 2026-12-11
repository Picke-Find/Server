package com.swyp.picke.domain.user.service.philosopher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.swyp.picke.domain.battle.entity.Battle;
import com.swyp.picke.domain.battle.entity.BattleOption;
import com.swyp.picke.domain.battle.entity.BattleOptionTag;
import com.swyp.picke.domain.battle.enums.BattleStatus;
import com.swyp.picke.domain.battle.repository.BattleOptionRepository;
import com.swyp.picke.domain.battle.repository.BattleOptionTagRepository;
import com.swyp.picke.domain.notification.enums.NotificationDetailCode;
import com.swyp.picke.domain.notification.service.NotificationService;
import com.swyp.picke.domain.tag.entity.Tag;
import com.swyp.picke.domain.tag.enums.TagType;
import com.swyp.picke.domain.user.entity.PhilosopherTypeHistory;
import com.swyp.picke.domain.user.entity.User;
import com.swyp.picke.domain.user.entity.UserProfile;
import com.swyp.picke.domain.user.enums.CharacterType;
import com.swyp.picke.domain.user.enums.PhilosopherType;
import com.swyp.picke.domain.user.enums.PhilosopherTypeTrigger;
import com.swyp.picke.domain.user.enums.UserRole;
import com.swyp.picke.domain.user.enums.UserStatus;
import com.swyp.picke.domain.user.repository.PhilosopherTypeHistoryRepository;
import com.swyp.picke.domain.user.repository.UserPhilosopherResultRepository;
import com.swyp.picke.domain.user.repository.UserProfileRepository;
import com.swyp.picke.domain.user.service.philosopher.PhilosopherResultService.TypeChange;
import com.swyp.picke.domain.vote.entity.BattleVote;
import com.swyp.picke.domain.vote.repository.BattleVoteRepository;
import com.swyp.picke.global.common.exception.CustomException;
import com.swyp.picke.global.common.exception.ErrorCode;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class PhilosopherResultServiceTest {

    @Mock private BattleVoteRepository battleVoteRepository;
    @Mock private BattleOptionRepository battleOptionRepository;
    @Mock private BattleOptionTagRepository battleOptionTagRepository;
    @Mock private UserProfileRepository userProfileRepository;
    @Mock private UserPhilosopherResultRepository userPhilosopherResultRepository;
    @Mock private PhilosopherTypeHistoryRepository philosopherTypeHistoryRepository;
    @Mock private NotificationService notificationService;
    @Mock private PhilosopherFeature philosopherFeature;

    @InjectMocks
    private PhilosopherResultService service;

    private final AtomicLong ids = new AtomicLong(1000);
    private User user;
    private UserProfile profile;

    @BeforeEach
    void setUp() {
        user = User.builder().userTag("u").nickname("nick").role(UserRole.USER).status(UserStatus.ACTIVE).build();
        ReflectionTestUtils.setField(user, "id", 1L);
        profile = UserProfile.builder().user(user).nickname("nick").characterType(CharacterType.OWL)
                .mannerTemperature(BigDecimal.valueOf(36.5)).build();
        lenient().when(userProfileRepository.findByUserId(1L)).thenReturn(Optional.of(profile));
        lenient().when(userPhilosopherResultRepository.findByUserId(1L)).thenReturn(Optional.empty());
        lenient().when(philosopherTypeHistoryRepository.save(any())).thenAnswer(invocation -> {
            PhilosopherTypeHistory history = invocation.getArgument(0);
            ReflectionTestUtils.setField(history, "id", 77L);
            return history;
        });
    }

    @Test
    @DisplayName("유형이 A → B 로 바뀌면 이력을 남기고, 알림 플래그가 켜져 있으면 앱 내 알림 1건을 만든다")
    void changeCreatesHistoryAndNotification() {
        profile.updatePhilosopherType(PhilosopherType.KANT);
        givenNietzscheVotes(5);
        when(philosopherFeature.isNotificationEnabled()).thenReturn(true);

        TypeChange change = service.recalculate(1L, PhilosopherTypeTrigger.POST_VOTE);

        assertThat(change.before()).isEqualTo(PhilosopherType.KANT);
        assertThat(change.after()).isEqualTo(PhilosopherType.NIETZSCHE);
        assertThat(change.notified()).isTrue();
        assertThat(profile.getPhilosopherType()).isEqualTo(PhilosopherType.NIETZSCHE);
        PhilosopherTypeHistory history = savedHistory();
        assertThat(history.getTrigger()).isEqualTo(PhilosopherTypeTrigger.POST_VOTE);
        assertThat(history.getNotifiedAt()).isNotNull();
        verify(notificationService).createNotification(1L, NotificationDetailCode.PHILOSOPHER_TYPE_CHANGED,
                PhilosopherResultService.TYPE_CHANGED_BODY, 77L);
    }

    @Test
    @DisplayName("알림 플래그가 꺼져 있으면 이력만 남기고 알림은 보류한다")
    void notificationDisabledKeepsHistoryPending() {
        profile.updatePhilosopherType(PhilosopherType.KANT);
        givenNietzscheVotes(5);
        when(philosopherFeature.isNotificationEnabled()).thenReturn(false);

        TypeChange change = service.recalculate(1L, PhilosopherTypeTrigger.MIGRATION);

        assertThat(change.notified()).isFalse();
        assertThat(savedHistory().getNotifiedAt()).isNull();
        verify(notificationService, never()).createNotification(anyLong(), any(), anyString(), any());
    }

    @Test
    @DisplayName("처음 5개를 채워 유형을 받는 것은 이력만 남기고 알림 대상이 아니다")
    void firstRevealIsNotNotified() {
        givenNietzscheVotes(5);

        TypeChange change = service.recalculate(1L, PhilosopherTypeTrigger.POST_VOTE);

        assertThat(change.before()).isNull();
        assertThat(change.after()).isEqualTo(PhilosopherType.NIETZSCHE);
        assertThat(savedHistory().isNotifiable()).isFalse();
        verify(notificationService, never()).createNotification(anyLong(), any(), anyString(), any());
    }

    @Test
    @DisplayName("유효 5개 미만이면 유형을 비워 잠금으로 바꾸고 알림은 보내지 않는다")
    void underThresholdLocks() {
        profile.updatePhilosopherType(PhilosopherType.KANT);
        givenNietzscheVotes(4);

        TypeChange change = service.recalculate(1L, PhilosopherTypeTrigger.MIGRATION);

        assertThat(change.after()).isNull();
        assertThat(profile.getPhilosopherType()).isNull();
        assertThat(savedHistory().getAfterType()).isNull();
        verify(notificationService, never()).createNotification(anyLong(), any(), anyString(), any());
    }

    @Test
    @DisplayName("유형이 그대로면 이력·알림을 만들지 않는다")
    void unchangedCreatesNothing() {
        profile.updatePhilosopherType(PhilosopherType.NIETZSCHE);
        givenNietzscheVotes(5);

        TypeChange change = service.recalculate(1L, PhilosopherTypeTrigger.POST_VOTE);

        assertThat(change.changed()).isFalse();
        verify(philosopherTypeHistoryRepository, never()).save(any());
        verify(notificationService, never()).createNotification(anyLong(), any(), anyString(), any());
    }

    @Test
    @DisplayName("보류된 일괄 전환 알림은 알림 플래그가 꺼져 있으면 보내지 않는다")
    void pendingNotificationsRequireFlag() {
        when(philosopherFeature.isNotificationEnabled()).thenReturn(false);

        assertThatThrownBy(() -> service.sendPendingMigrationNotifications())
                .isInstanceOf(CustomException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.PHILOSOPHER_NOTIFICATION_DISABLED);
    }

    @Test
    @DisplayName("보류된 일괄 전환 알림을 이력당 1건 만들고 보낸 시각을 남긴다")
    void pendingNotificationsAreSentOnce() {
        when(philosopherFeature.isNotificationEnabled()).thenReturn(true);
        PhilosopherTypeHistory history = PhilosopherTypeHistory.of(user, PhilosopherType.KANT, PhilosopherType.MARX,
                PhilosopherTypeTrigger.MIGRATION, 7);
        ReflectionTestUtils.setField(history, "id", 5L);
        when(philosopherTypeHistoryRepository.findPendingNotifications(PhilosopherTypeTrigger.MIGRATION))
                .thenReturn(List.of(history));

        assertThat(service.sendPendingMigrationNotifications()).isEqualTo(1);
        assertThat(history.getNotifiedAt()).isNotNull();
        verify(notificationService).createNotification(eq(1L), eq(NotificationDetailCode.PHILOSOPHER_TYPE_CHANGED),
                anyString(), eq(5L));
    }

    private PhilosopherTypeHistory savedHistory() {
        ArgumentCaptor<PhilosopherTypeHistory> captor = ArgumentCaptor.forClass(PhilosopherTypeHistory.class);
        verify(philosopherTypeHistoryRepository).save(captor.capture());
        return captor.getValue();
    }

    /** 배틀 n개: 고른 선택지는 니체·변화, 고르지 않은 선택지는 칸트·전통 */
    private void givenNietzscheVotes(int n) {
        Tag nietzsche = tag("니체", TagType.PHILOSOPHER);
        Tag kant = tag("칸트", TagType.PHILOSOPHER);
        Tag change = tag("변화", TagType.VALUE);
        Tag tradition = tag("전통", TagType.VALUE);
        Tag individual = tag("개인", TagType.VALUE);
        List<BattleVote> votes = new ArrayList<>();
        List<BattleOption> options = new ArrayList<>();
        List<BattleOptionTag> optionTags = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Battle battle = Battle.builder().title("b" + i).summary("s").status(BattleStatus.PUBLISHED).build();
            ReflectionTestUtils.setField(battle, "id", ids.incrementAndGet());
            BattleOption selected = option(battle);
            BattleOption other = option(battle);
            options.add(selected);
            options.add(other);
            optionTags.add(BattleOptionTag.builder().battleOption(selected).tag(nietzsche).build());
            optionTags.add(BattleOptionTag.builder().battleOption(selected).tag(change).build());
            optionTags.add(BattleOptionTag.builder().battleOption(selected).tag(individual).build());
            optionTags.add(BattleOptionTag.builder().battleOption(other).tag(kant).build());
            optionTags.add(BattleOptionTag.builder().battleOption(other).tag(tradition).build());
            votes.add(BattleVote.builder().user(user).battle(battle).preVoteOption(selected).postVoteOption(selected).build());
        }
        when(battleVoteRepository.findGeneralPostVotesWithOption(1L)).thenReturn(votes);
        when(battleOptionRepository.findByBattleIn(anyList())).thenReturn(options);
        when(battleOptionTagRepository.findByBattleOptionIdIn(anyList())).thenReturn(optionTags);
    }

    private BattleOption option(Battle battle) {
        BattleOption option = BattleOption.builder().battle(battle).title("o").stance("s").displayOrder(1).build();
        ReflectionTestUtils.setField(option, "id", ids.incrementAndGet());
        return option;
    }

    private Tag tag(String name, TagType type) {
        Tag tag = Tag.builder().name(name).type(type).build();
        ReflectionTestUtils.setField(tag, "id", ids.incrementAndGet());
        return tag;
    }
}
