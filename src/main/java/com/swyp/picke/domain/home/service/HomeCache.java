package com.swyp.picke.domain.home.service;

import com.swyp.picke.global.infra.redis.RedisJsonCache;
import java.time.Duration;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 홈 섹션 캐시 (#811). 조회수·댓글 수 같은 숫자는 TTL 동안 늦게 반영되고,
 * 어드민에서 배틀·퀴즈·투표·태그를 바꾸면 {@link #evict()} 로 바로 지운다.
 */
@Component
public class HomeCache {

    /** 응답 형식이 바뀌면 버전을 올려 배포 직후 옛 형식의 캐시를 읽지 않게 한다. */
    static final String KEY = "home:sections:v1";

    private final RedisJsonCache cache;
    private final Duration ttl;

    public HomeCache(RedisJsonCache cache, @Value("${picke.cache.home-ttl:3m}") Duration ttl) {
        this.cache = cache;
        this.ttl = ttl;
    }

    public HomeSections getOrLoad(Supplier<HomeSections> loader) {
        return cache.get(KEY, HomeSections.class).orElseGet(() -> {
            HomeSections sections = loader.get();
            cache.put(KEY, sections, ttl);
            return sections;
        });
    }

    public void evict() {
        cache.evict(KEY);
    }
}
