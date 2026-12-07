package com.swyp.picke.global.infra.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AiRouterTest {

    private static final AiProperties.Provider OPENAI =
            new AiProperties.Provider(null, "https://api.openai.com/v1", "key", null);

    @Test
    @DisplayName("기능마다 설정한 제공자·모델로 연결하고, 형식·토큰 파라미터 기본값을 채운다")
    void routesEachFeature() {
        AiProperties properties = AiTestSupport.properties("openai", OPENAI, "gpt-4o-mini");
        Map<String, AiProperties.Feature> features = new HashMap<>(properties.features());
        features.put("class-debate", new AiProperties.Feature("openai", "gpt-5.4-mini"));

        AiRouter router = new AiRouter(new AiProperties(properties.providers(), features));

        assertThat(router.modelOf(AiFeature.CLASS_DEBATE)).isEqualTo("gpt-5.4-mini");
        assertThat(router.modelOf(AiFeature.CLASS_TOPIC)).isEqualTo("gpt-4o-mini");
        AiRoute route = router.route(AiFeature.CLASS_DEBATE);
        assertThat(route.provider().type()).isEqualTo(AiProviderType.OPENAI_COMPATIBLE);
        assertThat(route.provider().maxTokensParam()).isEqualTo("max_completion_tokens");
        assertThat(route.url("/chat/completions")).isEqualTo("https://api.openai.com/v1/chat/completions");
    }

    @Test
    @DisplayName("설정이 빠진 기능이 있으면 서버가 뜰 때 바로 실패한다")
    void missingFeature_failsFast() {
        AiProperties properties = AiTestSupport.properties("openai", OPENAI, "gpt-4o-mini");
        Map<String, AiProperties.Feature> features = new HashMap<>(properties.features());
        features.remove("member-report");

        assertThatThrownBy(() -> new AiRouter(new AiProperties(properties.providers(), features)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ai.features.member-report");
    }

    @Test
    @DisplayName("없는 제공자를 고르면 서버가 뜰 때 바로 실패한다")
    void unknownProvider_failsFast() {
        AiProperties properties = AiTestSupport.properties("openai", OPENAI, "gpt-4o-mini");
        Map<String, AiProperties.Feature> features = new HashMap<>(properties.features());
        features.put("class-insight", new AiProperties.Feature("claude", "x"));

        assertThatThrownBy(() -> new AiRouter(new AiProperties(properties.providers(), features)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("provider 'claude'");
    }
}
