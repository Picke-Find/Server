package com.swyp.picke.global.infra.redis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.swyp.picke.domain.battle.dto.response.BattleTagResponse;
import com.swyp.picke.domain.battle.enums.BattleOptionLabel;
import com.swyp.picke.domain.home.dto.response.HomeEditorPickResponse;
import com.swyp.picke.domain.home.dto.response.HomeTodayVoteOptionResponse;
import com.swyp.picke.domain.home.dto.response.HomeTodayVoteResponse;
import com.swyp.picke.domain.home.service.HomeSections;
import com.swyp.picke.domain.tag.enums.TagType;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

class RedisJsonCacheTest {

    private final StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> valueOps = mock(ValueOperations.class);
    private final RedisJsonCache cache = new RedisJsonCache(redisTemplate, new ObjectMapper(), new RedisCircuit(Duration.ofSeconds(30)));

    @Test
    void 저장한_JSON_을_같은_값으로_되읽는다() {
        given(redisTemplate.opsForValue()).willReturn(valueOps);
        HomeSections sections = new HomeSections(
                List.of(new HomeEditorPickResponse(1L, "thumb", "A", "B", "제목", "요약",
                        List.of(new BattleTagResponse(7L, "윤리", TagType.CATEGORY)), 10, 90)),
                List.of(), List.of(), List.of(), List.of(),
                List.of(new HomeTodayVoteResponse(2L, "앞", "뒤", "요약", 5L,
                        List.of(new HomeTodayVoteOptionResponse(BattleOptionLabel.A, "찬성", "img")))),
                List.of());

        cache.put("k", sections, Duration.ofMinutes(3));
        ArgumentCaptor<String> json = ArgumentCaptor.forClass(String.class);
        verify(valueOps).set(eq("k"), json.capture(), eq(Duration.ofMinutes(3)));
        given(valueOps.get("k")).willReturn(json.getValue());

        assertThat(cache.get("k", HomeSections.class)).contains(sections);
    }

    @Test
    void Redis_가_죽어도_조회는_빈_값을_돌려준다() {
        given(redisTemplate.opsForValue()).willThrow(new RedisConnectionFailureException("down"));

        assertThat(cache.get("k", HomeSections.class)).isEmpty();
    }

    @Test
    void Redis_가_죽어도_저장과_삭제는_예외를_던지지_않는다() {
        given(redisTemplate.opsForValue()).willReturn(valueOps);
        willThrow(new RedisConnectionFailureException("down"))
                .given(valueOps).set(anyString(), anyString(), any(Duration.class));
        willThrow(new RedisConnectionFailureException("down")).given(redisTemplate).delete(anyString());

        assertThatCode(() -> cache.put("k", "v", Duration.ofMinutes(1))).doesNotThrowAnyException();
        assertThatCode(() -> cache.evict("k")).doesNotThrowAnyException();
    }

    @Test
    void 한_번_실패하면_차단_시간_동안_Redis_를_부르지_않는다() {
        given(redisTemplate.opsForValue()).willThrow(new RedisConnectionFailureException("down"));

        cache.get("k", HomeSections.class);
        cache.get("k", HomeSections.class);
        cache.put("k", "v", Duration.ofMinutes(1));
        cache.evict("k");

        org.mockito.Mockito.verify(redisTemplate, org.mockito.Mockito.times(1)).opsForValue();
        org.mockito.Mockito.verify(redisTemplate, org.mockito.Mockito.never()).delete(anyString());
    }

    @Test
    void 깨진_JSON_은_캐시가_없는_것으로_본다() {
        given(redisTemplate.opsForValue()).willReturn(valueOps);
        given(valueOps.get("k")).willReturn("{not json");

        assertThat(cache.get("k", HomeSections.class)).isEmpty();
    }
}
