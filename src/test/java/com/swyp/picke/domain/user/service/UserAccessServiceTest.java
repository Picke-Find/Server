package com.swyp.picke.domain.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.swyp.picke.domain.user.entity.User;
import com.swyp.picke.domain.user.enums.UserStatus;
import com.swyp.picke.domain.user.repository.UserDailyActivityRepository;
import com.swyp.picke.domain.user.repository.UserRepository;
import com.swyp.picke.global.infra.redis.RedisJsonCache;
import com.swyp.picke.global.infra.redis.RedisMarkerStore;
import com.swyp.picke.global.infra.redis.RedisMarkerStore.MarkResult;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class UserAccessServiceTest {

    private static final Duration TTL = Duration.ofMinutes(5);

    private final UserRepository userRepository = mock(UserRepository.class);
    private final UserDailyActivityRepository activityRepository = mock(UserDailyActivityRepository.class);
    private final RedisJsonCache cache = mock(RedisJsonCache.class);
    private final RedisMarkerStore markerStore = mock(RedisMarkerStore.class);
    private final UserAccessService service =
            new UserAccessService(userRepository, activityRepository, cache, markerStore, TTL);

    @AfterEach
    void clearSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void 캐시된_상태가_있으면_DB_를_조회하지_않는다() {
        given(cache.get("user:status:42", UserStatus.class)).willReturn(Optional.of(UserStatus.ACTIVE));

        assertThat(service.getStatus(42L)).contains(UserStatus.ACTIVE);
        verify(userRepository, never()).findById(any());
    }

    @Test
    void 캐시가_없으면_DB_에서_읽어_TTL_과_함께_저장한다() {
        given(cache.get("user:status:42", UserStatus.class)).willReturn(Optional.empty());
        User user = mock(User.class);
        given(user.getStatus()).willReturn(UserStatus.SUSPENDED);
        given(userRepository.findById(42L)).willReturn(Optional.of(user));

        assertThat(service.getStatus(42L)).contains(UserStatus.SUSPENDED);
        verify(cache).put("user:status:42", UserStatus.SUSPENDED, TTL);
    }

    @Test
    void 없는_사용자는_캐시하지_않는다() {
        given(cache.get("user:status:42", UserStatus.class)).willReturn(Optional.empty());
        given(userRepository.findById(42L)).willReturn(Optional.empty());

        assertThat(service.getStatus(42L)).isEmpty();
        verify(cache, never()).put(any(), any(), any());
    }

    @Test
    void 트랜잭션_안에서_상태_캐시를_지우면_커밋_뒤에_지운다() {
        TransactionSynchronizationManager.initSynchronization();

        service.evictStatus(42L);

        verify(cache, never()).evict(any());
        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        verify(cache).evict("user:status:42");
    }

    @Test
    void 트랜잭션_밖이면_바로_지운다() {
        service.evictStatus(42L);

        verify(cache).evict("user:status:42");
    }

    @Test
    void 오늘_처음_온_요청만_일일_활동을_기록한다() {
        String key = "user:active:" + LocalDate.now() + ":42";
        given(markerStore.markIfAbsent(eq(key), any())).willReturn(MarkResult.MARKED, MarkResult.ALREADY_MARKED);

        service.recordDailyActivity(42L);
        service.recordDailyActivity(42L);

        verify(activityRepository).markActive(42L, LocalDate.now());
    }

    @Test
    void Redis_에_닿지_못하면_예전처럼_매번_기록한다() {
        given(markerStore.markIfAbsent(any(), any())).willReturn(MarkResult.UNAVAILABLE);

        service.recordDailyActivity(42L);
        service.recordDailyActivity(42L);

        verify(activityRepository, org.mockito.Mockito.times(2)).markActive(42L, LocalDate.now());
    }

    @Test
    void 기록에_실패하면_표시를_지워_다음_요청에서_다시_시도한다() {
        String key = "user:active:" + LocalDate.now() + ":42";
        given(markerStore.markIfAbsent(eq(key), any())).willReturn(MarkResult.MARKED);
        willThrow(new RuntimeException("DB down")).given(activityRepository).markActive(any(), any());

        assertThatCode(() -> service.recordDailyActivity(42L)).doesNotThrowAnyException();
        verify(markerStore).unmark(key);
    }
}
