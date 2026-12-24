package com.swyp.picke.global.infra.redis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;

import com.swyp.picke.global.infra.redis.RedisMarkerStore.MarkResult;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

class RedisMarkerStoreTest {

    private final StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> valueOps = mock(ValueOperations.class);
    private final RedisMarkerStore store = new RedisMarkerStore(redisTemplate, new RedisCircuit(Duration.ofSeconds(30)));

    @Test
    void 처음이면_MARKED_이미_있으면_ALREADY_MARKED() {
        given(redisTemplate.opsForValue()).willReturn(valueOps);
        given(valueOps.setIfAbsent("k", "1", Duration.ofDays(2))).willReturn(true, false);

        assertThat(store.markIfAbsent("k", Duration.ofDays(2))).isEqualTo(MarkResult.MARKED);
        assertThat(store.markIfAbsent("k", Duration.ofDays(2))).isEqualTo(MarkResult.ALREADY_MARKED);
    }

    @Test
    void Redis_가_죽으면_UNAVAILABLE_이고_표시가_없는_것으로_본다() {
        given(redisTemplate.opsForValue()).willThrow(new RedisConnectionFailureException("down"));
        given(redisTemplate.hasKey(anyString())).willThrow(new RedisConnectionFailureException("down"));
        willThrow(new RedisConnectionFailureException("down")).given(redisTemplate).delete(anyString());

        assertThat(store.markIfAbsent("k", Duration.ofDays(2))).isEqualTo(MarkResult.UNAVAILABLE);
        assertThat(store.mark("k", Duration.ofMinutes(1))).isFalse();
        assertThat(store.isMarked("k")).isFalse();
        assertThatCode(() -> store.unmark("k")).doesNotThrowAnyException();
        // 첫 실패 뒤로는 차단 시간 동안 Redis 를 부르지 않는다
        org.mockito.Mockito.verify(redisTemplate, org.mockito.Mockito.times(1)).opsForValue();
        org.mockito.Mockito.verify(redisTemplate, org.mockito.Mockito.never()).hasKey(anyString());
    }

    @Test
    void 차단_시간이_지나면_다시_Redis_를_부른다() throws Exception {
        RedisMarkerStore shortStore = new RedisMarkerStore(redisTemplate, new RedisCircuit(Duration.ofMillis(10)));
        given(redisTemplate.hasKey("k")).willThrow(new RedisConnectionFailureException("down")).willReturn(true);

        assertThat(shortStore.isMarked("k")).isFalse();
        Thread.sleep(30);
        assertThat(shortStore.isMarked("k")).isTrue();
    }

    @Test
    void 표시하면_있는_것으로_본다() {
        given(redisTemplate.opsForValue()).willReturn(valueOps);
        given(redisTemplate.hasKey("k")).willReturn(true);

        assertThat(store.mark("k", Duration.ofMinutes(1))).isTrue();
        assertThat(store.isMarked("k")).isTrue();
        org.mockito.Mockito.verify(valueOps).set(anyString(), anyString(), any(Duration.class));
    }
}
