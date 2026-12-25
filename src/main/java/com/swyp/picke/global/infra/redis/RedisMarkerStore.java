package com.swyp.picke.global.infra.redis;

import java.time.Duration;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * 값 없이 키가 있는지만 보는 표시 저장소 (#813). 로그아웃 토큰 블랙리스트, 하루 1번 처리 같은 곳에 쓴다.
 * Redis 장애 시에는 예외를 던지지 않고, 호출한 쪽이 Redis 없이 하던 대로 동작하도록 결과로 알린다.
 * 연결에 실패하면 {@link RedisCircuit} 차단 시간 동안 Redis 를 부르지 않는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RedisMarkerStore {

    private static final String MARK = "1";

    private final StringRedisTemplate redisTemplate;
    private final RedisCircuit circuit;

    public enum MarkResult {
        /** 처음 표시했다 */
        MARKED,
        /** 이미 표시돼 있었다 */
        ALREADY_MARKED,
        /** Redis 에 닿지 못했다 */
        UNAVAILABLE
    }

    /** 키가 없을 때만 TTL 과 함께 표시한다 (SET NX). */
    public MarkResult markIfAbsent(String key, Duration ttl) {
        if (!circuit.allows()) {
            return MarkResult.UNAVAILABLE;
        }
        try {
            Boolean marked = redisTemplate.opsForValue().setIfAbsent(key, MARK, ttl);
            return Boolean.TRUE.equals(marked) ? MarkResult.MARKED : MarkResult.ALREADY_MARKED;
        } catch (Exception e) {
            circuit.recordFailure();
            log.warn("Redis 표시 실패. key={}: {}", key, e.getMessage());
            return MarkResult.UNAVAILABLE;
        }
    }

    /** TTL 과 함께 표시한다. 저장하지 못하면 false. */
    public boolean mark(String key, Duration ttl) {
        if (!circuit.allows()) {
            return false;
        }
        try {
            redisTemplate.opsForValue().set(key, MARK, ttl);
            return true;
        } catch (Exception e) {
            circuit.recordFailure();
            log.warn("Redis 표시 실패. key={}: {}", key, e.getMessage());
            return false;
        }
    }

    /** 표시돼 있는지. Redis 에 닿지 못하면 표시가 없는 것으로 본다. */
    public boolean isMarked(String key) {
        if (!circuit.allows()) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(redisTemplate.hasKey(key));
        } catch (Exception e) {
            circuit.recordFailure();
            log.warn("Redis 표시 확인 실패, 표시가 없는 것으로 봅니다. key={}: {}", key, e.getMessage());
            return false;
        }
    }

    public void unmark(String key) {
        if (!circuit.allows()) {
            return;
        }
        try {
            redisTemplate.delete(key);
        } catch (Exception e) {
            circuit.recordFailure();
            log.warn("Redis 표시 삭제 실패. key={}: {}", key, e.getMessage());
        }
    }
}
