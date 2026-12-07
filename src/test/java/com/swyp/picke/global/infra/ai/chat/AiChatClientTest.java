package com.swyp.picke.global.infra.ai.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.swyp.picke.global.infra.ai.AiFeature;
import com.swyp.picke.global.infra.ai.AiProperties;
import com.swyp.picke.global.infra.ai.AiRouter;
import com.swyp.picke.global.infra.ai.AiTestSupport;
import com.swyp.picke.global.infra.ai.AiTestSupport.FakeProvider;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AiChatClientTest {

    private static final String OK = """
            {"model":"gpt-x-2026","choices":[{"message":{"content":"{\\"a\\":1}"},"finish_reason":"stop"}],
             "usage":{"prompt_tokens":12,"completion_tokens":5,"prompt_tokens_details":{"cached_tokens":8}}}
            """;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private static AiChatClient client(String baseUrl, String apiKey, String maxTokensParam) {
        AiProperties properties = AiTestSupport.properties("p",
                new AiProperties.Provider(null, baseUrl, apiKey, maxTokensParam), "model-a");
        return new AiChatClient(new AiRouter(properties), List.of(new OpenAiCompatibleChatProvider()));
    }

    @Test
    @DisplayName("OpenAI 호환 형식으로 보내고 내용·토큰을 돌려준다")
    void sendsOpenAiCompatibleRequest() throws Exception {
        try (FakeProvider server = new FakeProvider(OK)) {
            AiChatResult result = client(server.baseUrl(), "secret", null).chat(AiFeature.CLASS_INSIGHT,
                    AiChatRequest.json("sys", "user", 900).withTemperature(0.3));

            assertThat(server.path.get()).isEqualTo("/v1/chat/completions");
            assertThat(server.authorization.get()).isEqualTo("Bearer secret");
            JsonNode body = objectMapper.readTree(server.body.get());
            assertThat(body.path("model").asText()).isEqualTo("model-a");
            assertThat(body.path("messages").get(0).path("role").asText()).isEqualTo("system");
            assertThat(body.path("messages").get(1).path("content").asText()).isEqualTo("user");
            assertThat(body.path("response_format").path("type").asText()).isEqualTo("json_object");
            assertThat(body.path("temperature").asDouble()).isEqualTo(0.3);
            assertThat(body.path("max_completion_tokens").asInt()).isEqualTo(900);
            assertThat(body.has("max_tokens")).isFalse();

            assertThat(result.content()).isEqualTo("{\"a\":1}");
            assertThat(result.truncated()).isFalse();
            assertThat(result.inputTokens()).isEqualTo(12);
            assertThat(result.outputTokens()).isEqualTo(5);
            assertThat(result.cachedInputTokens()).isEqualTo(8);
        }
    }

    @Test
    @DisplayName("일반 텍스트 요청은 JSON 모드·temperature 를 넣지 않고, 제공자별 토큰 파라미터 이름을 따른다")
    void textRequest_usesProviderTokenParam() throws Exception {
        try (FakeProvider server = new FakeProvider(OK)) {
            client(server.baseUrl(), "secret", "max_tokens").chat(AiFeature.PERSPECTIVE_GENERATION,
                    AiChatRequest.text("sys", "user", 200));

            JsonNode body = objectMapper.readTree(server.body.get());
            assertThat(body.has("response_format")).isFalse();
            assertThat(body.has("temperature")).isFalse();
            assertThat(body.path("max_tokens").asInt()).isEqualTo(200);
            assertThat(body.has("max_completion_tokens")).isFalse();
        }
    }

    @Test
    @DisplayName("chatJson 은 응답 내용을 JSON 으로 파싱해 돌려준다")
    void chatJson_parsesContent() throws Exception {
        try (FakeProvider server = new FakeProvider(OK)) {
            JsonNode json = client(server.baseUrl(), "secret", null).chatJson(AiFeature.BATTLE_SCRIPT, "sys", "user");
            assertThat(json.path("a").asInt()).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("출력 한도에서 잘린 응답은 truncated 로 알린다")
    void lengthFinish_isTruncated() {
        AiChatResult result = OpenAiCompatibleChatProvider.parse(java.util.Map.of(
                "choices", List.of(java.util.Map.of("message", java.util.Map.of("content", "{\"a\""), "finish_reason", "length"))),
                "m");
        assertThat(result.truncated()).isTrue();
        assertThat(result.inputTokens()).isNull();
        assertThat(result.cachedInputTokens()).isNull(); // 캐시 정보를 주지 않는 제공자
    }

    @Test
    @DisplayName("내용이 비었거나 choices 가 없으면 실패한다")
    void emptyResponse_fails() {
        assertThatThrownBy(() -> OpenAiCompatibleChatProvider.parse(java.util.Map.of("choices", List.of()), "m"))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> OpenAiCompatibleChatProvider.parse(java.util.Map.of(
                "choices", List.of(java.util.Map.of("message", java.util.Map.of("content", " ")))), "m"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("API 키가 비어 있는 제공자는 호출할 때 설정 이름과 함께 실패한다")
    void blankApiKey_fails() {
        AiChatClient client = client("http://127.0.0.1:1/v1", "", null);
        assertThatThrownBy(() -> client.chat(AiFeature.CLASS_TOPIC, AiChatRequest.json("s", "u", 10)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ai.providers.p.api-key");
    }
}
