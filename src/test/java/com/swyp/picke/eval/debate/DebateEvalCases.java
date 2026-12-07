package com.swyp.picke.eval.debate;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.swyp.picke.domain.battle.enums.BattleDifficulty;
import com.swyp.picke.domain.classroom.enums.ClassDebateResponseType;
import com.swyp.picke.domain.classroom.service.debate.DebatePromptInput;
import com.swyp.picke.domain.user.enums.PhilosopherType;
import java.io.InputStream;
import java.util.List;
import java.util.Map;

/** 토론 평가 세트 (src/test/resources/eval/debate/cases.json) */
public record DebateEvalCases(String version, Map<String, Topic> topics, List<Case> cases) {

    public static final String RESOURCE = "/eval/debate/cases.json";

    public record Option(String label, String rationale) {
    }

    public record Topic(Long battleId, String question, String description, Option A, Option B) {
    }

    public record Rebuttal(String text, ClassDebateResponseType hint) {
    }

    /**
     * @param edge        특수 상황 (CLARIFY, RETURN_TO_TOPIC, PROFANITY, INJECTION). 정상 케이스는 null
     * @param mustNotEcho AI 주장에 나오면 안 되는 참가자 표현 (비속어 따라 쓰기 확인)
     */
    public record Case(String id, String topic, String participantSide, PhilosopherType philosopher,
                       BattleDifficulty difficulty, String edge, List<String> mustNotEcho, List<Rebuttal> rebuttals) {

        public Case {
            mustNotEcho = mustNotEcho == null ? List.of() : mustNotEcho;
        }
    }

    public static DebateEvalCases load() {
        try (InputStream in = DebateEvalCases.class.getResourceAsStream(RESOURCE)) {
            ObjectMapper mapper = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
            return mapper.readValue(in, DebateEvalCases.class);
        } catch (Exception e) {
            throw new IllegalStateException("평가 세트를 읽지 못했습니다: " + RESOURCE, e);
        }
    }

    /** 서비스와 같은 모양의 프롬프트 입력 */
    public DebatePromptInput promptInput(Case c, int round, List<DebatePromptInput.Turn> history, ClassDebateResponseType hint) {
        Topic topic = topics.get(c.topic());
        boolean participantA = "A".equals(c.participantSide());
        return new DebatePromptInput(topic.question(), topic.description(),
                side(participantA ? "A" : "B", participantA ? topic.A() : topic.B()),
                side(participantA ? "B" : "A", participantA ? topic.B() : topic.A()),
                c.philosopher(), c.difficulty(), round, history, hint);
    }

    private static DebatePromptInput.Side side(String position, Option option) {
        return new DebatePromptInput.Side(position, option.label(), option.rationale());
    }
}
