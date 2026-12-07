package com.swyp.picke.global.infra.ai.chat;

/**
 * 제공자와 무관한 채팅 요청.
 *
 * @param jsonOutput      true 면 JSON 객체 하나로만 답하게 한다 (프롬프트에도 JSON 형식을 적어야 한다)
 * @param maxOutputTokens 출력 토큰 한도. null 이면 제공자 기본값
 * @param temperature     null 이면 제공자 기본값
 */
public record AiChatRequest(String systemPrompt, String userPrompt, boolean jsonOutput,
                            Integer maxOutputTokens, Double temperature) {

    public static AiChatRequest text(String systemPrompt, String userPrompt, Integer maxOutputTokens) {
        return new AiChatRequest(systemPrompt, userPrompt, false, maxOutputTokens, null);
    }

    public static AiChatRequest json(String systemPrompt, String userPrompt, Integer maxOutputTokens) {
        return new AiChatRequest(systemPrompt, userPrompt, true, maxOutputTokens, null);
    }

    public AiChatRequest withTemperature(double value) {
        return new AiChatRequest(systemPrompt, userPrompt, jsonOutput, maxOutputTokens, value);
    }
}
