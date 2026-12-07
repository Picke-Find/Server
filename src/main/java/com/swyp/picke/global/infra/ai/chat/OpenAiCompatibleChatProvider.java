package com.swyp.picke.global.infra.ai.chat;

import com.swyp.picke.global.infra.ai.AiHttp;
import com.swyp.picke.global.infra.ai.AiProviderType;
import com.swyp.picke.global.infra.ai.AiRoute;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

/**
 * OpenAI Chat Completions 형식 ({base-url}/chat/completions).
 * OpenAI 외에도 같은 형식을 받는 Gemini(OpenAI 호환 주소)·OpenRouter 등을 주소·키만 바꿔 쓴다.
 */
@Component
public class OpenAiCompatibleChatProvider implements AiChatProvider {

    @Override
    public AiProviderType type() {
        return AiProviderType.OPENAI_COMPATIBLE;
    }

    @Override
    public AiChatResult chat(AiRoute route, AiChatRequest request) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", route.model());
        body.put("messages", List.of(
                Map.of("role", "system", "content", request.systemPrompt()),
                Map.of("role", "user", "content", request.userPrompt())));
        if (request.jsonOutput()) {
            body.put("response_format", Map.of("type", "json_object"));
        }
        if (request.temperature() != null) {
            body.put("temperature", request.temperature());
        }
        if (request.maxOutputTokens() != null) {
            // gpt-5 계열은 max_tokens 를 받지 않는다. 제공자마다 이름이 달라 설정으로 둔다
            body.put(route.provider().maxTokensParam(), request.maxOutputTokens());
        }

        Map<String, Object> response = AiHttp.restClient(route.feature().readTimeout()).post()
                .uri(route.url("/chat/completions"))
                .header("Authorization", AiHttp.bearer(route))
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(new ParameterizedTypeReference<Map<String, Object>>() {
                });
        return parse(response, route.model());
    }

    static AiChatResult parse(Map<String, Object> response, String model) {
        if (response == null) {
            throw new IllegalStateException("empty response from provider");
        }
        if (!(response.get("choices") instanceof List<?> choices) || choices.isEmpty()
                || !(choices.get(0) instanceof Map<?, ?> choice)) {
            throw new IllegalStateException("no choices in provider response");
        }
        String content = choice.get("message") instanceof Map<?, ?> message && message.get("content") instanceof String s
                ? s : null;
        if (content == null || content.isBlank()) {
            throw new IllegalStateException("empty content from provider");
        }
        boolean truncated = "length".equals(choice.get("finish_reason"));
        Integer inputTokens = null;
        Integer outputTokens = null;
        Integer cachedInputTokens = null;
        if (response.get("usage") instanceof Map<?, ?> usage) {
            inputTokens = toInt(usage.get("prompt_tokens"));
            outputTokens = toInt(usage.get("completion_tokens"));
            if (usage.get("prompt_tokens_details") instanceof Map<?, ?> details) {
                cachedInputTokens = toInt(details.get("cached_tokens"));
            }
        }
        String responseModel = response.get("model") instanceof String m ? m : model;
        return new AiChatResult(content, truncated, inputTokens, outputTokens, cachedInputTokens, responseModel);
    }

    private static Integer toInt(Object value) {
        return value instanceof Number n ? n.intValue() : null;
    }
}
