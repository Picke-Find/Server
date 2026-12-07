package com.swyp.picke.global.infra.ai.chat;

import com.swyp.picke.global.infra.ai.AiProviderType;
import com.swyp.picke.global.infra.ai.AiRoute;

/** 제공자 API 형식 하나의 채팅 구현. 새 형식을 붙일 때 이 인터페이스를 구현한 빈을 추가한다 */
public interface AiChatProvider {

    AiProviderType type();

    /** 내용이 비었거나 응답 형식이 맞지 않으면 IllegalStateException */
    AiChatResult chat(AiRoute route, AiChatRequest request);
}
