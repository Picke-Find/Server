package com.swyp.picke.global.infra.ai;

/**
 * 제공자 API 형식. 같은 형식이면 주소·키만 바꿔 여러 회사를 쓸 수 있다.
 * 형식이 다른 제공자(예: Anthropic Messages API)를 붙일 때는 값을 추가하고 그 형식의 구현을 만든다.
 */
public enum AiProviderType {
    /** OpenAI Chat Completions 형식. OpenAI, Gemini(OpenAI 호환 주소), OpenRouter 등 */
    OPENAI_COMPATIBLE
}
