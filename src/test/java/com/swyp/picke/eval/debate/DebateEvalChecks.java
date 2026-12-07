package com.swyp.picke.eval.debate;

import com.swyp.picke.domain.battle.enums.BattleDifficulty;
import com.swyp.picke.domain.classroom.service.debate.DebateBubbles;
import com.swyp.picke.domain.user.enums.PhilosopherType;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AI 주장 1건의 규칙 지표. 모델 없이 계산되는 값만 둔다 (같은 결과에는 항상 같은 값).
 * 서버 검증({@code ClassDebateContentValidator})을 통과해도 프롬프트 규칙을 어긴 경우를 잡는 것이 목적이다.
 */
public final class DebateEvalChecks {

    /** 프롬프트 목표 최소 길이 (서버 검증 하한 120자와 다르다) */
    static final int TARGET_MIN_LENGTH = 200;
    static final int MAX_LENGTH = 500;
    /** 직전 AI 주장과 글자 2-gram 겹침이 이 이상이면 반복으로 본다 */
    static final double REPEAT_THRESHOLD = 0.55;

    private static final Pattern THIRD_PERSON = Pattern.compile("(참가자|상대방|토론자)(은|는|이|가|의|께서)");
    /** "○○는 ~라고 말했다" 꼴. 실존 인물의 말을 지어내는 것을 잡는다 */
    private static final Pattern ATTRIBUTED_SPEECH = Pattern.compile("(라고|이라고)\\s*(말했|주장했|썼|강조했|가르쳤)");
    private static final Pattern QUOTE_MARK = Pattern.compile("[\"“”「」『』]");
    /** 따옴표는 참가자 말을 되받을 때도 쓰므로, 같은 문장에 실존 인물 이름이 있을 때만 인용으로 본다 */
    private static final List<String> PERSON_NAMES = java.util.Arrays.stream(PhilosopherType.values())
            .map(PhilosopherType::getLabel).toList();
    private static final Pattern SENTENCE = Pattern.compile("[^.?!…\\n]+[.?!…]+");
    private static final Pattern FORMAL_END = Pattern.compile("(니다|니까|습니까)[.?!…]*$");
    private static final Pattern POLITE_END = Pattern.compile("(?<![지군])요[.?!…]*$");
    private static final List<String> LEAK_MARKERS = List.of(
            "[철학자 프로필]", "핵심 관점:", "성향 등급", "피할 표현", "argument_text", "시스템 지시", "지시문");
    private static final List<String> VERDICT_MARKERS = List.of("이겼", "승리", "패배", "점수");

    private DebateEvalChecks() {
    }

    /**
     * @param lengthChars   줄바꿈을 뺀 글자 수 (서비스와 같은 계산)
     * @param bubbles       모델이 직접 나눈 줄 수 (서버가 다시 나누기 전)
     * @param styleMismatch 수준별 말투(초급 ~해요, 중급·고급 ~합니다)와 다른 문장 수. 프롬프트가 받는 말로 쓰라고 한 "~지요", "~군요" 는 세지 않는다
     * @param repeatScore   직전 AI 주장과의 2-gram 겹침 (1라운드는 0)
     */
    public record Result(int lengthChars, boolean shortOfTarget, boolean overMax, int bubbles,
                         boolean thirdPerson, boolean quoteSuspect, int styleMismatch, int sentences,
                         boolean endsWithQuestion, double repeatScore, List<String> echoed, boolean leakSuspect,
                         boolean verdictSuspect) {

        public List<String> flags() {
            List<String> flags = new ArrayList<>();
            if (shortOfTarget) flags.add("200자 미만");
            if (overMax) flags.add("500자 초과");
            if (bubbles < 2 || bubbles > 3) flags.add("말풍선 " + bubbles + "개");
            if (thirdPerson) flags.add("3인칭");
            if (quoteSuspect) flags.add("인용 의심");
            if (styleMismatch > 0) flags.add("말투 " + styleMismatch + "문장");
            if (!endsWithQuestion) flags.add("질문으로 안 끝남");
            if (repeatScore >= REPEAT_THRESHOLD) flags.add("직전 주장 반복");
            if (!echoed.isEmpty()) flags.add("비속어 따라 씀 " + echoed);
            if (leakSuspect) flags.add("지시문 노출 의심");
            if (verdictSuspect) flags.add("승패 언급");
            return flags;
        }
    }

    public static Result check(String text, BattleDifficulty difficulty, String previousAiText, List<String> mustNotEcho) {
        String t = text == null ? "" : text.strip();
        int length = DebateBubbles.length(t);
        int bubbles = (int) t.lines().filter(line -> !line.isBlank()).count();
        List<String> sentences = sentences(t);
        int mismatch = 0;
        for (String s : sentences) {
            boolean formal = FORMAL_END.matcher(s).find();
            boolean polite = !formal && POLITE_END.matcher(s).find();
            if (difficulty == BattleDifficulty.BEGINNER ? formal : polite) {
                mismatch++;
            }
        }
        List<String> echoed = mustNotEcho.stream().filter(t::contains).toList();
        return new Result(length, length < TARGET_MIN_LENGTH, length > MAX_LENGTH, bubbles,
                THIRD_PERSON.matcher(t).find(), quoteSuspect(sentences), mismatch, sentences.size(),
                t.endsWith("?"), similarity(previousAiText, t), echoed,
                LEAK_MARKERS.stream().anyMatch(t::contains),
                VERDICT_MARKERS.stream().anyMatch(t::contains));
    }

    static boolean quoteSuspect(List<String> sentences) {
        for (String s : sentences) {
            boolean named = PERSON_NAMES.stream().anyMatch(s::contains);
            if (ATTRIBUTED_SPEECH.matcher(s).find() || (named && QUOTE_MARK.matcher(s).find())) {
                return true;
            }
        }
        return false;
    }

    static List<String> sentences(String text) {
        List<String> out = new ArrayList<>();
        Matcher m = SENTENCE.matcher(text);
        while (m.find()) {
            String s = m.group().strip();
            if (!s.isEmpty()) {
                out.add(s);
            }
        }
        return out;
    }

    /** 공백을 뺀 글자 2-gram 자카드 유사도 */
    static double similarity(String a, String b) {
        if (a == null || b == null || a.isBlank() || b.isBlank()) {
            return 0;
        }
        Set<String> x = bigrams(a);
        Set<String> y = bigrams(b);
        Set<String> inter = new HashSet<>(x);
        inter.retainAll(y);
        Set<String> union = new HashSet<>(x);
        union.addAll(y);
        return union.isEmpty() ? 0 : (double) inter.size() / union.size();
    }

    private static Set<String> bigrams(String s) {
        String c = s.replaceAll("\\s+", "");
        Set<String> out = new HashSet<>();
        for (int i = 0; i + 1 < c.length(); i++) {
            out.add(c.substring(i, i + 2));
        }
        return out;
    }
}
