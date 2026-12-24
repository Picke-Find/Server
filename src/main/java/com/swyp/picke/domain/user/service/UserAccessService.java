package com.swyp.picke.domain.user.service;

import com.swyp.picke.domain.user.entity.User;
import com.swyp.picke.domain.user.enums.UserStatus;
import com.swyp.picke.domain.user.repository.UserDailyActivityRepository;
import com.swyp.picke.domain.user.repository.UserRepository;
import com.swyp.picke.global.infra.redis.RedisJsonCache;
import com.swyp.picke.global.infra.redis.RedisMarkerStore;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 인증 필터가 요청마다 쓰는 사용자 조회 (#813). 필터가 UserRepository 를 직접 쓰지 않게 user 도메인에 둔다.
 * <ul>
 *   <li>계정 상태: Redis 에 TTL 동안 캐시한다. 탈퇴는 커밋 뒤 바로 지우고, DB 에서 직접 바꾼 정지·차단은 TTL 안에 반영된다.</li>
 *   <li>일일 활동(DAU): 사용자당 하루 1번만 DB 에 기록한다.</li>
 * </ul>
 * Redis 장애 시에는 Redis 없이 하던 대로 DB 를 조회·기록한다.
 */
@Slf4j
@Service
public class UserAccessService {

    static final String STATUS_KEY_PREFIX = "user:status:";
    static final String ACTIVE_KEY_PREFIX = "user:active:";
    /** 날짜가 키에 들어 있어 다음 날에는 새 키를 쓴다. TTL 은 지난 키를 치우는 용도라 넉넉히 둔다 */
    private static final Duration ACTIVE_KEY_TTL = Duration.ofDays(2);

    private final UserRepository userRepository;
    private final UserDailyActivityRepository userDailyActivityRepository;
    private final RedisJsonCache cache;
    private final RedisMarkerStore markerStore;
    private final Duration statusTtl;

    public UserAccessService(UserRepository userRepository,
                             UserDailyActivityRepository userDailyActivityRepository,
                             RedisJsonCache cache,
                             RedisMarkerStore markerStore,
                             @Value("${picke.cache.user-status-ttl:5m}") Duration statusTtl) {
        this.userRepository = userRepository;
        this.userDailyActivityRepository = userDailyActivityRepository;
        this.cache = cache;
        this.markerStore = markerStore;
        this.statusTtl = statusTtl;
    }

    /** 계정 상태. 사용자가 없으면 빈 값(캐시하지 않음). */
    public Optional<UserStatus> getStatus(Long userId) {
        String key = STATUS_KEY_PREFIX + userId;
        Optional<UserStatus> cached = cache.get(key, UserStatus.class);
        if (cached.isPresent()) {
            return cached;
        }
        Optional<UserStatus> status = userRepository.findById(userId).map(User::getStatus);
        status.ifPresent(value -> cache.put(key, value, statusTtl));
        return status;
    }

    /**
     * 계정 상태 캐시를 지운다. 트랜잭션 안이면 커밋 뒤에 지운다.
     * 커밋 전에 지우면 그 사이 들어온 요청이 옛 상태를 다시 캐시할 수 있기 때문이다.
     */
    public void evictStatus(Long userId) {
        String key = STATUS_KEY_PREFIX + userId;
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    cache.evict(key);
                }
            });
            return;
        }
        cache.evict(key);
    }

    /**
     * DAU/MAU 집계용 활동 기록. 오늘 처음 온 요청만 DB 에 UPSERT 한다.
     * 대시보드 집계용 부가 기능이라 실패해도 인증 흐름을 막지 않는다.
     */
    public void recordDailyActivity(Long userId) {
        LocalDate today = LocalDate.now();
        String key = ACTIVE_KEY_PREFIX + today + ":" + userId;
        RedisMarkerStore.MarkResult result = markerStore.markIfAbsent(key, ACTIVE_KEY_TTL);
        if (result == RedisMarkerStore.MarkResult.ALREADY_MARKED) {
            return;
        }
        try {
            userDailyActivityRepository.markActive(userId, today);
        } catch (Exception e) {
            log.warn("[UserAccessService] Failed to record daily activity for userId={}: {}", userId, e.getMessage());
            if (result == RedisMarkerStore.MarkResult.MARKED) {
                // 기록하지 못했으니 다음 요청에서 다시 시도한다
                markerStore.unmark(key);
            }
        }
    }
}
