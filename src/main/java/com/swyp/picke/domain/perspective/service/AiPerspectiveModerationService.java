package com.swyp.picke.domain.perspective.service;

import com.swyp.picke.domain.perspective.enums.PerspectiveStatus;
import com.swyp.picke.domain.perspective.repository.PerspectiveRepository;
import com.swyp.picke.global.infra.ai.AiFeature;
import com.swyp.picke.global.infra.ai.chat.AiChatClient;
import com.swyp.picke.global.infra.ai.chat.AiChatRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/** 일반 배틀 관점을 AI 로 검수해 공개·반려한다 (AiFeature.PERSPECTIVE_MODERATION) */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiPerspectiveModerationService {

    // 프롬프트는 추후 결정
    private static final String SYSTEM_PROMPT =
            "당신은 콘텐츠 검수 AI입니다. 입력된 텍스트에 욕설, 혐오 발언, 폭력적 표현, 성적 표현, 특정인을 향한 공격적 내용이 포함되어 있는지 판단하세요. " +
            "문제가 있으면 'REJECT', 없으면 'APPROVE' 딱 한 단어만 응답하세요.";

    private static final int MAX_ATTEMPTS = 2;
    private static final int WAIT_TIMEOUT_MS = 2000;

    private final PerspectiveRepository perspectiveRepository;

    private final AiChatClient aiChatClient;

    @Async
    public void moderate(Long perspectiveId, String content) {
        Exception lastException = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                String result = callAi(content);
                PerspectiveStatus newStatus = result.contains("APPROVE")
                        ? PerspectiveStatus.PUBLISHED
                        : PerspectiveStatus.REJECTED;

                perspectiveRepository.findById(perspectiveId).ifPresent(p -> {
                    if (p.getStatus() == PerspectiveStatus.PENDING) {
                        if (newStatus == PerspectiveStatus.PUBLISHED) p.publish();
                        else p.reject();
                        perspectiveRepository.save(p);
                    }
                });
                return;
            } catch (Exception e) {
                lastException = e;
                if (attempt < MAX_ATTEMPTS) {
                    try { Thread.sleep(WAIT_TIMEOUT_MS); } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        }
        log.error("AI 검수 최종 실패 (재시도 소진). perspectiveId={}", perspectiveId, lastException);
        perspectiveRepository.findById(perspectiveId).ifPresent(p -> {
            if (p.getStatus() == PerspectiveStatus.PENDING) {
                p.updateStatus(PerspectiveStatus.MODERATION_FAILED);
                perspectiveRepository.save(p);
            }
        });
    }

    private String callAi(String content) {
        return aiChatClient.chat(AiFeature.PERSPECTIVE_MODERATION, AiChatRequest.text(SYSTEM_PROMPT, content, 10))
                .content().trim().toUpperCase();
    }
}
