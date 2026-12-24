package com.swyp.picke.domain.home.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.swyp.picke.global.infra.redis.RedisJsonCache;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class HomeCacheTest {

    private static final Duration TTL = Duration.ofMinutes(3);
    private static final HomeSections SECTIONS = new HomeSections(
            List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of());

    private final RedisJsonCache redisJsonCache = mock(RedisJsonCache.class);
    private final HomeCache homeCache = new HomeCache(redisJsonCache, TTL);

    @Test
    void 캐시가_있으면_DB_에서_읽지_않는다() {
        given(redisJsonCache.get(HomeCache.KEY, HomeSections.class)).willReturn(Optional.of(SECTIONS));
        AtomicInteger loads = new AtomicInteger();

        HomeSections result = homeCache.getOrLoad(() -> {
            loads.incrementAndGet();
            return SECTIONS;
        });

        assertThat(result).isSameAs(SECTIONS);
        assertThat(loads).hasValue(0);
        verify(redisJsonCache, never()).put(HomeCache.KEY, SECTIONS, TTL);
    }

    @Test
    void 캐시가_없으면_읽어서_TTL_과_함께_저장한다() {
        given(redisJsonCache.get(HomeCache.KEY, HomeSections.class)).willReturn(Optional.empty());

        HomeSections result = homeCache.getOrLoad(() -> SECTIONS);

        assertThat(result).isSameAs(SECTIONS);
        verify(redisJsonCache).put(HomeCache.KEY, SECTIONS, TTL);
    }

    @Test
    void 비우면_키를_지운다() {
        homeCache.evict();

        verify(redisJsonCache).evict(HomeCache.KEY);
    }
}
