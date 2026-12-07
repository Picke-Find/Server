package com.swyp.picke.global.infra.ai.moderation;

import com.swyp.picke.global.infra.ai.AiFeature;
import com.swyp.picke.global.infra.ai.AiHttp;
import com.swyp.picke.global.infra.ai.AiRoute;
import com.swyp.picke.global.infra.ai.AiRouter;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

/**
 * 유해성 검열 ({base-url}/moderations, OpenAI Moderation 형식).
 * 입력이 걸린 범주(categories 중 true) 이름만 돌려주고, 어떤 범주를 막을지는 호출하는 쪽이 정한다.
 * OpenAI Moderation 은 과금되지 않으므로 ai_jobs 에 기록하지 않는다.
 */
@Component
@RequiredArgsConstructor
public class AiModerationClient {

    private final AiRouter router;

    /** 걸린 범주 이름 (예: harassment/threatening). 걸린 것이 없으면 빈 집합 */
    public Set<String> flaggedCategories(String text) {
        AiRoute route = router.route(AiFeature.CONTENT_MODERATION);
        Map<String, Object> response = AiHttp.restClient(route.feature().readTimeout()).post()
                .uri(route.url("/moderations"))
                .header("Authorization", AiHttp.bearer(route))
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("model", route.model(), "input", text))
                .retrieve()
                .body(new ParameterizedTypeReference<Map<String, Object>>() {
                });
        return parse(response);
    }

    static Set<String> parse(Map<String, Object> response) {
        if (response == null) {
            throw new IllegalStateException("empty response from moderation");
        }
        if (!(response.get("results") instanceof List<?> results) || results.isEmpty()
                || !(results.get(0) instanceof Map<?, ?> first)) {
            throw new IllegalStateException("no results in moderation response");
        }
        Set<String> flagged = new LinkedHashSet<>();
        if (first.get("categories") instanceof Map<?, ?> categories) {
            categories.forEach((name, value) -> {
                if (Boolean.TRUE.equals(value)) {
                    flagged.add(String.valueOf(name));
                }
            });
        }
        return flagged;
    }
}
