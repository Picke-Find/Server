package com.swyp.picke.domain.recommendation.service;

import com.swyp.picke.domain.recommendation.dto.response.RecommendationListResponse;
import com.swyp.picke.global.infra.redis.RedisJsonCache;
import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 추천 API 의 인기 배틀 후보 공용 캐시 (#812). 사용자와 상관없이 인기 점수순 상위 배틀을 응답 형태로 담고,
 * 참여한 배틀은 {@link RecommendationService} 가 사용자마다 메모리에서 걸러낸다.
 * 조회수·참여 수는 TTL 동안 늦게 반영되고, 어드민에서 배틀·태그를 바꾸면 {@link #evict()} 로 바로 지운다.
 */
@Component
public class PopularBattleCache {

    /** 응답 형식이 바뀌면 버전을 올려 배포 직후 옛 형식의 캐시를 읽지 않게 한다. */
    static final String KEY = "recommendation:popular:v1";

    private final RedisJsonCache cache;
    private final Duration ttl;

    public PopularBattleCache(RedisJsonCache cache, @Value("${picke.cache.recommendation-ttl:3m}") Duration ttl) {
        this.cache = cache;
        this.ttl = ttl;
    }

    public Candidates getOrLoad(Supplier<Candidates> loader) {
        return cache.get(KEY, Candidates.class).orElseGet(() -> {
            Candidates candidates = loader.get();
            cache.put(KEY, candidates, ttl);
            return candidates;
        });
    }

    public void evict() {
        cache.evict(KEY);
    }

    /**
     * 인기 점수순 후보.
     *
     * @param items     인기 점수순 배틀
     * @param truncated 개수 제한에 걸려 뒤에 배틀이 더 있을 수 있는지
     */
    public record Candidates(List<RecommendationListResponse.Item> items, boolean truncated) {
    }
}
