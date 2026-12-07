package com.swyp.picke.domain.perspective.service;

import com.swyp.picke.domain.battle.entity.Battle;
import com.swyp.picke.domain.battle.entity.BattleOption;
import com.swyp.picke.global.infra.ai.AiFeature;
import com.swyp.picke.global.infra.ai.chat.AiChatClient;
import com.swyp.picke.global.infra.ai.chat.AiChatRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/** 배틀 자동 등록 시 선택지를 지지하는 관점 초안을 AI 로 만든다 (AiFeature.PERSPECTIVE_GENERATION) */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiPerspectiveGenerationService {

    private static final String SYSTEM_PROMPT =
            "당신은 철학적 토론 배틀에서 특정 입장을 지지하는 관점을 작성하는 AI입니다. " +
            "주어진 배틀 주제와 옵션 정보를 바탕으로, 해당 옵션을 지지하는 자신만의 관점을 한국어로 100자 이내로 작성하세요. " +
            "자연스럽고 간결하며, 일반인이 직접 쓴 것처럼 작성하세요. 관점 텍스트만 출력하세요.";

    private final AiChatClient aiChatClient;

    public String generate(Battle battle, BattleOption option) {
        String userPrompt = String.format(
                "배틀 제목: %s\n배틀 설명: %s\n지지할 옵션: %s\n해당 옵션의 입장: %s",
                battle.getTitle(), battle.getDescription(), option.getTitle(), option.getStance()
        );
        return aiChatClient.chat(AiFeature.PERSPECTIVE_GENERATION, AiChatRequest.text(SYSTEM_PROMPT, userPrompt, 200))
                .content().trim();
    }
}
