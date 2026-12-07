package com.swyp.picke.global.infra.ai.chat;

/**
 * 제공자와 무관한 채팅 응답.
 *
 * @param truncated 출력 한도에서 잘렸는지. 잘린 JSON 은 불완전하므로 호출하는 쪽이 실패로 다룬다
 */
public record AiChatResult(String content, boolean truncated, Integer inputTokens, Integer outputTokens, String model) {
}
