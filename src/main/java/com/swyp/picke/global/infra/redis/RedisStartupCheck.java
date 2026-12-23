package com.swyp.picke.global.infra.redis;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.stereotype.Component;

/**
 * 서버가 뜬 뒤 Redis 에 PING 을 한 번 보내 연결 여부를 로그로 남긴다 (#810).
 * Redis 는 캐시로만 쓰므로 연결에 실패해도 서버 기동은 막지 않는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "picke.redis.startup-check-enabled", havingValue = "true", matchIfMissing = true)
public class RedisStartupCheck {

    private final RedisConnectionFactory connectionFactory;

    @EventListener(ApplicationReadyEvent.class)
    public void ping() {
        long startedAt = System.nanoTime();
        try (RedisConnection connection = connectionFactory.getConnection()) {
            String reply = connection.ping();
            long elapsedMs = (System.nanoTime() - startedAt) / 1_000_000;
            log.info("Redis 연결 확인: {} ({}ms)", reply, elapsedMs);
        } catch (Exception e) {
            log.warn("Redis 연결 실패, Redis 없이 계속 실행합니다: {}", e.getMessage());
        }
    }
}
