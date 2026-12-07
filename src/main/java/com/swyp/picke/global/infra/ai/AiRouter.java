package com.swyp.picke.global.infra.ai;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 기능 → 제공자·모델 연결. 설정이 빠진 기능이 있으면 서버가 뜰 때 바로 실패시켜, 운영 중에 처음 호출될 때 터지지 않게 한다.
 */
@Component
@EnableConfigurationProperties(AiProperties.class)
public class AiRouter {

    private final Map<AiFeature, AiRoute> routes = new EnumMap<>(AiFeature.class);

    public AiRouter(AiProperties properties) {
        List<String> errors = new ArrayList<>();
        for (AiFeature feature : AiFeature.values()) {
            AiProperties.Feature config = properties.features().get(feature.key());
            if (config == null || isBlank(config.provider()) || isBlank(config.model())) {
                errors.add("ai.features." + feature.key() + " 에 provider, model 이 필요합니다");
                continue;
            }
            AiProperties.Provider provider = properties.providers().get(config.provider());
            if (provider == null || isBlank(provider.baseUrl())) {
                errors.add("ai.features." + feature.key() + " 의 provider '" + config.provider()
                        + "' 가 ai.providers 에 없거나 base-url 이 비어 있습니다");
                continue;
            }
            routes.put(feature, new AiRoute(feature, config.provider(), provider, config.model()));
        }
        if (!errors.isEmpty()) {
            throw new IllegalStateException("AI 설정 오류: " + String.join(" / ", errors));
        }
    }

    public AiRoute route(AiFeature feature) {
        return routes.get(feature);
    }

    /** ai_jobs 등에 기록할 모델 이름 */
    public String modelOf(AiFeature feature) {
        return routes.get(feature).model();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
