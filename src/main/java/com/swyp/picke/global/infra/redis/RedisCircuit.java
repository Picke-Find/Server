package com.swyp.picke.global.infra.redis;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Redis 차단 장치 (#813). Redis 에 한 번 실패하면 정해진 시간 동안 Redis 를 부르지 않는다.
 * Redis 가 죽었을 때 요청마다 연결 시도·타임아웃을 기다리느라 응답이 느려지는 것을 막는다.
 * 그동안 캐시·표시 저장소는 Redis 가 없는 것처럼 동작한다.
 */
@Component
public class RedisCircuit {

    private final long cooldownMillis;
    private volatile long openUntilMillis;

    public RedisCircuit(@Value("${picke.redis.failure-cooldown:30s}") Duration cooldown) {
        this.cooldownMillis = cooldown.toMillis();
    }

    /** 지금 Redis 를 불러도 되는지 */
    public boolean allows() {
        return System.currentTimeMillis() >= openUntilMillis;
    }

    /** Redis 호출이 실패했다. 차단 시간 동안 Redis 를 건너뛴다 */
    public void recordFailure() {
        openUntilMillis = System.currentTimeMillis() + cooldownMillis;
    }
}
