package com.swyp.picke.global.infra.redis;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * 값을 JSON 으로 Redis 에 저장하는 캐시 (#811).
 * Redis 는 캐시로만 쓰므로 연결·직렬화에 실패하면 로그만 남기고 캐시가 없는 것처럼 동작한다.
 * 연결에 실패하면 {@link RedisCircuit} 차단 시간 동안 Redis 를 부르지 않는다 (#813).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RedisJsonCache {

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final RedisCircuit circuit;

    public <T> Optional<T> get(String key, Class<T> type) {
        if (!circuit.allows()) {
            return Optional.empty();
        }
        String json;
        try {
            json = redisTemplate.opsForValue().get(key);
        } catch (Exception e) {
            circuit.recordFailure();
            log.warn("Redis 캐시 조회 실패, DB 에서 읽습니다. key={}: {}", key, e.getMessage());
            return Optional.empty();
        }
        if (json == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(objectMapper.readValue(json, type));
        } catch (Exception e) {
            log.warn("Redis 캐시 조회 실패, DB 에서 읽습니다. key={}: {}", key, e.getMessage());
            return Optional.empty();
        }
    }

    public void put(String key, Object value, Duration ttl) {
        if (!circuit.allows()) {
            return;
        }
        String json;
        try {
            json = objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            log.warn("Redis 캐시 직렬화 실패. key={}: {}", key, e.getMessage());
            return;
        }
        try {
            redisTemplate.opsForValue().set(key, json, ttl);
        } catch (Exception e) {
            circuit.recordFailure();
            log.warn("Redis 캐시 저장 실패. key={}: {}", key, e.getMessage());
        }
    }

    public void evict(String key) {
        if (!circuit.allows()) {
            log.warn("Redis 차단 중이라 캐시를 지우지 못했습니다. TTL 이 지나면 사라집니다. key={}", key);
            return;
        }
        try {
            redisTemplate.delete(key);
        } catch (Exception e) {
            circuit.recordFailure();
            log.warn("Redis 캐시 삭제 실패, TTL 이 지나면 사라집니다. key={}: {}", key, e.getMessage());
        }
    }
}
