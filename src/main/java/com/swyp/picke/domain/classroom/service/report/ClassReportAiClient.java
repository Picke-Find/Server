package com.swyp.picke.domain.classroom.service.report;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.swyp.picke.global.infra.ai.AiFeature;
import com.swyp.picke.global.infra.ai.chat.AiChatClient;
import com.swyp.picke.global.infra.ai.chat.AiChatRequest;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 클래스(주제 추천·반박 분류·AI 철학자 토론·리포트)용 JSON 채팅 호출.
 * 제공자·모델은 기능({@link AiFeature})별 설정을 따르고, 여기서는 클래스 쪽 공통 규칙만 맡는다.
 * - JSON 으로만 받고, 출력 한도에서 잘렸거나 JSON 이 아니면 {@link ReportValidationException} 으로 실패시킨다 (A13)
 * - usage 토큰을 함께 돌려준다 (PRD §21 비용 기록). 제공자 호출 한도 45초 (PRD §22)
 */
@Component
@RequiredArgsConstructor
public class ClassReportAiClient {

    private static final double TEMPERATURE = 0.3;

    private final ObjectMapper objectMapper;
    private final AiChatClient aiChatClient;

    /** 파싱된 JSON 본문과 토큰 사용량. cachedInputTokens 는 inputTokens 중 제공자 캐시로 처리된 몫 (모르면 null) */
    public record AiChatResult(Map<String, Object> json, String rawContent, Integer inputTokens, Integer outputTokens,
                               Integer cachedInputTokens) {

        public AiChatResult(Map<String, Object> json, String rawContent, Integer inputTokens, Integer outputTokens) {
            this(json, rawContent, inputTokens, outputTokens, null);
        }
    }

    /** ai_jobs 에 기록할 모델 이름 */
    public String modelOf(AiFeature feature) {
        return aiChatClient.modelOf(feature);
    }

    public AiChatResult chatJson(AiFeature feature, String systemPrompt, String userPrompt, int maxOutputTokens) {
        com.swyp.picke.global.infra.ai.chat.AiChatResult result = aiChatClient.chat(feature,
                AiChatRequest.json(systemPrompt, userPrompt, maxOutputTokens).withTemperature(TEMPERATURE));
        if (result.truncated()) {
            // 출력 한도에서 잘린 JSON 은 불완전하므로 성공으로 다루지 않는다 (A13)
            throw new ReportValidationException("OUTPUT_TRUNCATED");
        }
        Map<String, Object> json;
        try {
            json = objectMapper.readValue(result.content(), new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception e) {
            throw new ReportValidationException("INVALID_JSON");
        }
        return new AiChatResult(json, result.content(), result.inputTokens(), result.outputTokens(), result.cachedInputTokens());
    }
}
