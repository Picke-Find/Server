package com.swyp.picke.global.infra.ai.chat;

/**
 * 제공자와 무관한 채팅 응답.
 *
 * @param truncated         출력 한도에서 잘렸는지. 잘린 JSON 은 불완전하므로 호출하는 쪽이 실패로 다룬다
 * @param inputTokens       입력 토큰 전체 (캐시된 토큰 포함)
 * @param cachedInputTokens 입력 중 제공자 캐시로 처리된 토큰 (OpenAI 는 입력 단가의 10%). 제공자가 알려 주지 않으면 null
 */
public record AiChatResult(String content, boolean truncated, Integer inputTokens, Integer outputTokens,
                           Integer cachedInputTokens, String model) {
}
