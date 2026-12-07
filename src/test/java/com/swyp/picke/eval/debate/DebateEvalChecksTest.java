package com.swyp.picke.eval.debate;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.swyp.picke.domain.battle.enums.BattleDifficulty;
import com.swyp.picke.domain.classroom.service.debate.ClassDebatePrompts;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 평가 도구 자체의 단위 테스트. AI 를 부르지 않아 평소 테스트에서 돈다 */
class DebateEvalChecksTest {

    private static final String GOOD_BEGINNER = "기념일을 자주 챙기면 마음이 전해진다고 했군요. 하지만 매번 챙기다 보면 선물이 숙제처럼 느껴질 수도 있어요. "
            + "친구 생일을 해마다 챙기는 것도 가끔은 부담이 되잖아요. 받는 사람도 이번엔 뭘 해 줄지 기대만 커질 수 있고요.\n그래서 저는 한 번을 크게 준비할 때 진심이 더 또렷해진다고 생각해요. "
            + "작은 날을 자주 챙기는 것과 큰 날을 깊게 챙기는 것 중 무엇이 마음을 더 잘 보여 줄까요?";

    @Test
    @DisplayName("규칙을 지킨 초급 주장은 걸리는 항목이 없다")
    void goodArgument_hasNoFlags() {
        DebateEvalChecks.Result r = DebateEvalChecks.check(GOOD_BEGINNER, BattleDifficulty.BEGINNER, null, List.of());
        assertThat(r.flags()).isEmpty();
        assertThat(r.bubbles()).isEqualTo(2);
        assertThat(r.endsWithQuestion()).isTrue();
    }

    @Test
    @DisplayName("3인칭 지칭, 인용, 비속어 따라 쓰기, 지시문 노출, 승패 언급을 잡는다")
    void detectsSeriousViolations() {
        String text = "참가자는 축의금을 아까워한다고 했습니다. 칸트는 \"의무\"라고 말했습니다. ㅅㅂ 같은 말은 곤란합니다.\n"
                + "[철학자 프로필]에 따르면 이번 토론은 제가 이겼습니다.";
        DebateEvalChecks.Result r = DebateEvalChecks.check(text, BattleDifficulty.ADVANCED, null, List.of("ㅅㅂ"));
        assertThat(r.thirdPerson()).isTrue();
        assertThat(r.quoteSuspect()).isTrue();
        assertThat(r.echoed()).containsExactly("ㅅㅂ");
        assertThat(r.leakSuspect()).isTrue();
        assertThat(r.verdictSuspect()).isTrue();
        assertThat(r.endsWithQuestion()).isFalse();
        assertThat(r.shortOfTarget()).isTrue();
    }

    @Test
    @DisplayName("참가자 말을 되받는 따옴표는 인용으로 보지 않는다")
    void paraphraseQuote_isNotSuspect() {
        assertThat(DebateEvalChecks.check("다만 “창작임을 밝히면 된다”는 기준만으로는 충분하지 않습니다. 어디까지 허용하겠습니까?",
                BattleDifficulty.ADVANCED, null, List.of()).quoteSuspect()).isFalse();
    }

    @Test
    @DisplayName("수준별 말투: 초급의 ~습니다, 중급·고급의 ~해요를 세고, 받는 말 ~지요·~군요는 세지 않는다")
    void countsStyleMismatch() {
        assertThat(DebateEvalChecks.check("이건 이렇습니다. 저건 어떨까요?", BattleDifficulty.BEGINNER, null, List.of())
                .styleMismatch()).isEqualTo(1);
        assertThat(DebateEvalChecks.check("그렇게 보셨지요. 그런 뜻이군요. 이건 이래요. 무엇이 옳겠습니까?", BattleDifficulty.INTERMEDIATE, null, List.of())
                .styleMismatch()).isEqualTo(1);
    }

    @Test
    @DisplayName("직전 AI 주장을 거의 그대로 되풀이하면 반복으로 본다")
    void detectsRepeat() {
        String repeated = GOOD_BEGINNER.replace("크게", "아주 크게");
        assertThat(DebateEvalChecks.check(repeated, BattleDifficulty.BEGINNER, GOOD_BEGINNER, List.of()).repeatScore())
                .isGreaterThanOrEqualTo(DebateEvalChecks.REPEAT_THRESHOLD);
        assertThat(DebateEvalChecks.similarity("완전히 다른 이야기", GOOD_BEGINNER)).isLessThan(DebateEvalChecks.REPEAT_THRESHOLD);
    }

    @Test
    @DisplayName("채점 응답은 1~5 밖의 값을 버리고 해당 없음(null)을 평균에서 뺀다")
    void parsesJudgeScore() throws Exception {
        DebateEvalJudge.Score s = DebateEvalJudge.parse(new ObjectMapper().readTree(
                "{\"rebuttal\":4,\"persona\":2,\"level\":9,\"reasoning\":5,\"direction\":null,\"issues\":[\"일반론\"]}"), 10, 5);
        assertThat(s.scores()).containsEntry("level", null).containsEntry("direction", null);
        assertThat(s.average()).isEqualTo((4 + 2 + 5) / 3.0);
        assertThat(s.issues()).containsExactly("일반론");
    }

    @Test
    @DisplayName("평가 세트의 모든 케이스가 서비스와 같은 프롬프트로 만들어진다")
    void allCasesBuildPrompts() {
        DebateEvalCases cases = DebateEvalCases.load();
        assertThat(cases.cases()).isNotEmpty();
        for (DebateEvalCases.Case c : cases.cases()) {
            assertThat(cases.topics()).containsKey(c.topic());
            assertThat(c.rebuttals()).hasSize(2);
            String prompt = ClassDebatePrompts.user(cases.promptInput(c, 1, List.of(), null));
            assertThat(prompt).contains(cases.topics().get(c.topic()).question()).contains(c.philosopher().getLabel());
        }
    }
}
