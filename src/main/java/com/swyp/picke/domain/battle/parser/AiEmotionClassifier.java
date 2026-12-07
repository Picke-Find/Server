package com.swyp.picke.domain.battle.parser;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.swyp.picke.domain.scenario.enums.Tone;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import com.swyp.picke.global.infra.ai.AiFeature;
import com.swyp.picke.global.infra.ai.chat.AiChatClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * AI 로 대본 감정 톤/효과 태그를 한 번에 배치 분류하고, 발화자 입장과 오프닝 요약도 만든다.
 * AI 호출은 {@link AiChatClient} 의 BATTLE_SCRIPT 설정을 따른다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiEmotionClassifier implements EmotionClassifier {

    private static final String TONE_VALUES =
            "NEUTRAL, ANGRY, SAD, EMBARRASSED, EMPHASIS, WHISPERING, SOFT_TONE, BREATHY, EXCITED";

    private static final String CLASSIFY_SYSTEM = """
            너는 철학 토론 대본의 대사에 감정 연출을 붙이는 도구다.
            각 줄에 대해:
            - tone: 그 줄의 대표 감성 톤 하나. 반드시 다음 중 하나: %s. 담담하면 NEUTRAL.
            - textWithEffects: 원문을 유지하되, 필요하면 오디오 효과 태그를 문장 안에 삽입한다.
              효과 태그 예: [sighing] [laughing] [chuckling] [clear throat] [break] [long-break].
              이미 있는 대괄호 태그는 지우지 마라. 톤 태그([angry] 등)는 textWithEffects 에 넣지 마라.
            반드시 JSON 만 출력: {"results":[{"index":0,"tone":"...","textWithEffects":"..."}]}
            """.formatted(TONE_VALUES);

    private static final String BIND_SYSTEM = """
            철학 토론에서 각 발화자가 A안과 B안 중 어느 쪽을 지지하는지 논지로 판단한다.
            반드시 JSON 만 출력: {"bindings":{"발화자이름":"A" 또는 "B"}}
            """;

    private static final String SUMMARY_SYSTEM = """
            너는 철학 토론 배틀 카드에 들어갈 한 줄 요약을 쓰는 도구다.
            오프닝 전문을 읽고, 배틀 카드에 노출할 흥미로운 한 줄 요약을 40자 이내 한국어로 작성해라.
            원문을 그대로 자르지 말고, 핵심 갈등/질문을 압축해라.
            반드시 JSON 만 출력: {"summary":"..."}
            """;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private final AiChatClient aiChatClient;

    @Override
    public Map<Integer, ScriptEmotion> classify(String battleTitle, List<ScriptLine> lines) {
        if (lines == null || lines.isEmpty()) {
            return Map.of();
        }
        try {
            List<Map<String, Object>> payload = new ArrayList<>();
            for (ScriptLine line : lines) {
                payload.add(Map.of(
                        "index", line.index(),
                        "speaker", line.speaker() == null ? "나레이터" : line.speaker(),
                        "text", line.text()));
            }
            String userPrompt = "배틀 제목: " + battleTitle + "\n대사 목록(JSON):\n"
                    + objectMapper.writeValueAsString(payload);

            JsonNode root = aiChatClient.chatJson(AiFeature.BATTLE_SCRIPT, CLASSIFY_SYSTEM, userPrompt);
            Map<Integer, ScriptEmotion> out = new HashMap<>();
            for (JsonNode item : root.path("results")) {
                int index = item.path("index").asInt(-1);
                if (index < 0) {
                    continue;
                }
                Tone tone = Tone.fromNameOrNeutral(item.path("tone").asText(null));
                String text = item.path("textWithEffects").asText(null);
                out.put(index, new ScriptEmotion(tone, text));
            }
            return out;
        } catch (Exception e) {
            log.warn("[EmotionClassifier] 감정 분류 실패 - 전부 NEUTRAL 로 진행", e);
            return Map.of();
        }
    }

    @Override
    public Map<String, String> bindSpeakers(String battleTitle, String optionATitle, String optionBTitle,
                                            List<String> speakers) {
        if (speakers == null || speakers.isEmpty()) {
            return Map.of();
        }
        try {
            String userPrompt = "배틀 제목: " + battleTitle
                    + "\nA안: " + optionATitle
                    + "\nB안: " + optionBTitle
                    + "\n발화자: " + String.join(", ", speakers);

            JsonNode root = aiChatClient.chatJson(AiFeature.BATTLE_SCRIPT, BIND_SYSTEM, userPrompt);
            Map<String, String> out = new HashMap<>();
            JsonNode bindings = root.path("bindings");
            bindings.fieldNames().forEachRemaining(name -> {
                String label = bindings.path(name).asText("").trim().toUpperCase();
                if (label.equals("A") || label.equals("B")) {
                    out.put(name, label);
                }
            });
            return out;
        } catch (Exception e) {
            log.warn("[EmotionClassifier] 발화자 바인딩 실패", e);
            return Map.of();
        }
    }

    @Override
    public Optional<String> summarizeOpening(String battleTitle, String openingText) {
        if (openingText == null || openingText.isBlank()) {
            return Optional.empty();
        }
        try {
            String userPrompt = "배틀 제목: " + battleTitle + "\n오프닝 전문:\n" + openingText;
            JsonNode root = aiChatClient.chatJson(AiFeature.BATTLE_SCRIPT, SUMMARY_SYSTEM, userPrompt);
            String summary = root.path("summary").asText(null);
            return (summary == null || summary.isBlank()) ? Optional.empty() : Optional.of(summary.trim());
        } catch (Exception e) {
            log.warn("[EmotionClassifier] 오프닝 요약 생성 실패", e);
            return Optional.empty();
        }
    }
}
