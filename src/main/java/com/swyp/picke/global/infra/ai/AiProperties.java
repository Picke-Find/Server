package com.swyp.picke.global.infra.ai;

import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * AI 제공자와 기능별 선택 설정 ({@code ai.*}).
 * <pre>
 * ai:
 *   providers:
 *     openai: { base-url: https://api.openai.com/v1, api-key: ... }
 *   features:
 *     class-debate: { provider: openai, model: gpt-5.4-mini }
 * </pre>
 */
@ConfigurationProperties(prefix = "ai")
public record AiProperties(Map<String, Provider> providers, Map<String, Feature> features) {

    public AiProperties {
        providers = providers == null ? Map.of() : providers;
        features = features == null ? Map.of() : features;
    }

    /**
     * @param type           API 형식. 비우면 OpenAI 호환
     * @param baseUrl        예: https://api.openai.com/v1 (뒤에 /chat/completions 등을 붙인다)
     * @param apiKey         비어 있으면 이 제공자를 쓰는 기능이 호출될 때 실패한다
     * @param maxTokensParam 출력 토큰 한도 파라미터 이름. 비우면 max_completion_tokens
     */
    public record Provider(AiProviderType type, String baseUrl, String apiKey, String maxTokensParam) {

        public Provider {
            type = type == null ? AiProviderType.OPENAI_COMPATIBLE : type;
            maxTokensParam = maxTokensParam == null || maxTokensParam.isBlank() ? "max_completion_tokens" : maxTokensParam;
        }
    }

    /** @param provider {@code ai.providers} 의 이름, @param model 그 제공자의 모델 이름 */
    public record Feature(String provider, String model) {
    }
}
