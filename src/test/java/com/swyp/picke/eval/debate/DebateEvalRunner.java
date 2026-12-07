package com.swyp.picke.eval.debate;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.swyp.picke.domain.classroom.enums.ClassDebateResponseType;
import com.swyp.picke.domain.classroom.enums.ClassDebateSpeaker;
import com.swyp.picke.domain.classroom.service.debate.ClassDebateContentValidator;
import com.swyp.picke.domain.classroom.service.debate.ClassDebatePrompts;
import com.swyp.picke.domain.classroom.service.debate.DebatePromptInput;
import com.swyp.picke.domain.classroom.service.debate.DebateValidationException;
import com.swyp.picke.domain.classroom.service.report.ClassReportAiClient;
import com.swyp.picke.domain.classroom.service.report.ReportValidationException;
import com.swyp.picke.global.infra.ai.AiFeature;
import com.swyp.picke.global.infra.ai.AiProperties;
import com.swyp.picke.global.infra.ai.AiRouter;
import com.swyp.picke.global.infra.ai.chat.AiChatClient;
import com.swyp.picke.global.infra.ai.chat.OpenAiCompatibleChatProvider;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * AI 철학자 토론 품질 평가. 평소 테스트에서는 돌지 않고 {@code ./gradlew evalDebate} 로만 실행한다 (실제 AI 호출, 과금).
 * <p>
 * 서비스와 같은 프롬프트({@link ClassDebatePrompts})·응답 검증({@link ClassDebateContentValidator})·보정 1회 흐름으로
 * 케이스마다 3라운드를 돌리고, 규칙 지표({@link DebateEvalChecks})와 AI 채점({@link DebateEvalJudge})을 모아
 * build/eval/debate/&lt;시각&gt;-&lt;모델&gt;/ 아래에 report.md, results.jsonl, summary.json 을 남긴다.
 * <p>
 * 환경변수: EVAL_PROVIDER(openai) EVAL_MODEL(gpt-5.4-mini) EVAL_JUDGE_PROVIDER(openai) EVAL_JUDGE_MODEL(gpt-4.1)
 * EVAL_JUDGE(true) EVAL_REPEAT(1) EVAL_CASES(id 쉼표 목록) EVAL_CONCURRENCY(4) EVAL_LABEL
 * EVAL_PRICE_IN / EVAL_PRICE_OUT / EVAL_PRICE_CACHED (평가 모델 1M 토큰당 USD, 주면 비용 계산. 캐시 단가를 빼면 캐시 할인 없이 계산) EVAL_KRW(1400)
 */
@Tag("eval")
class DebateEvalRunner {

    /** 서비스와 같다 (ClassDebateService: 첫 호출 + 보정 1회) */
    private static final int MAX_CALLS = 2;
    private static final int ROUNDS = 3;
    /** 비용 추정 기준: 학생 30명 × 3라운드 */
    private static final int CLASS_TURNS = 30 * ROUNDS;

    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules()
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS).enable(SerializationFeature.INDENT_OUTPUT);

    /** AI 주장 1건의 평가 결과 */
    record Turn(String caseId, int run, int round, String edge, ClassDebateResponseType hint, String rebuttal,
                boolean finalOk, String finalError, boolean firstPassOk, String firstError, int calls,
                long firstLatencyMs, long totalLatencyMs, int inputTokens, int outputTokens, int cachedInputTokens,
                String text, String focus, DebateEvalChecks.Result checks, DebateEvalJudge.Score judge,
                String judgeError) {
    }

    @Test
    void evaluate() throws Exception {
        String provider = env("EVAL_PROVIDER", "openai");
        String model = env("EVAL_MODEL", "gpt-5.4-mini");
        boolean judgeOn = Boolean.parseBoolean(env("EVAL_JUDGE", "true"));
        int repeat = Integer.parseInt(env("EVAL_REPEAT", "1"));
        int concurrency = Integer.parseInt(env("EVAL_CONCURRENCY", "4"));
        Assumptions.assumeTrue(!blank(apiKey(provider)), provider + " API 키가 없어 평가를 건너뜁니다");

        ClassReportAiClient subject = new ClassReportAiClient(new ObjectMapper(), chatClient(provider, model));
        DebateEvalJudge judge = judgeOn
                ? new DebateEvalJudge(chatClient(env("EVAL_JUDGE_PROVIDER", "openai"), env("EVAL_JUDGE_MODEL", "gpt-4.1")))
                : null;
        ClassDebateContentValidator validator = new ClassDebateContentValidator();

        DebateEvalCases cases = DebateEvalCases.load();
        Set<String> only = blank(System.getenv("EVAL_CASES")) ? Set.of()
                : Arrays.stream(System.getenv("EVAL_CASES").split(",")).map(String::strip).collect(Collectors.toSet());
        List<DebateEvalCases.Case> selected = cases.cases().stream()
                .filter(c -> only.isEmpty() || only.contains(c.id())).toList();

        LocalDateTime startedAt = LocalDateTime.now();
        ExecutorService executor = Executors.newFixedThreadPool(concurrency);
        List<Future<List<Turn>>> futures = new ArrayList<>();
        for (int run = 1; run <= repeat; run++) {
            for (DebateEvalCases.Case c : selected) {
                int r = run;
                futures.add(executor.submit(() -> runCase(cases, c, r, subject, validator, judge)));
            }
        }
        List<Turn> turns = new ArrayList<>();
        for (Future<List<Turn>> f : futures) {
            turns.addAll(f.get());
        }
        executor.shutdown();
        turns.sort(Comparator.comparing(Turn::caseId).thenComparing(Turn::run).thenComparing(Turn::round));

        String label = blank(System.getenv("EVAL_LABEL")) ? "" : "-" + System.getenv("EVAL_LABEL");
        Path dir = Path.of("build", "eval", "debate",
                startedAt.format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + "-" + model.replaceAll("[^A-Za-z0-9.-]", "_") + label);
        Files.createDirectories(dir);
        DebateEvalReport.Meta meta = new DebateEvalReport.Meta(provider, model, judge == null ? null : judge.model(),
                ClassDebatePrompts.PROMPT_VERSION, DebateEvalJudge.RUBRIC_VERSION, cases.version(),
                selected.size(), repeat, startedAt, LocalDateTime.now(), price("EVAL_PRICE_IN"), price("EVAL_PRICE_OUT"), price("EVAL_PRICE_CACHED"),
                Double.parseDouble(env("EVAL_KRW", "1400")), CLASS_TURNS);
        DebateEvalReport report = new DebateEvalReport(meta, turns);

        // 비용이 든 실행 결과부터 남긴다
        ObjectMapper line = new ObjectMapper().findAndRegisterModules();
        StringBuilder jsonl = new StringBuilder();
        for (Turn t : turns) {
            jsonl.append(line.writeValueAsString(t)).append('\n');
        }
        Files.writeString(dir.resolve("results.jsonl"), jsonl);
        Files.writeString(dir.resolve("report.md"), report.markdown());
        Files.writeString(dir.resolve("summary.json"), json.writeValueAsString(report.summary()));
        System.out.println(report.console());
        System.out.println("\n리포트: " + dir.toAbsolutePath().resolve("report.md"));
    }

    private List<Turn> runCase(DebateEvalCases cases, DebateEvalCases.Case c, int run, ClassReportAiClient subject,
                               ClassDebateContentValidator validator, DebateEvalJudge judge) {
        List<Turn> out = new ArrayList<>();
        List<DebatePromptInput.Turn> history = new ArrayList<>();
        String previousAi = null;
        for (int round = 1; round <= ROUNDS; round++) {
            DebateEvalCases.Rebuttal rebuttal = round == 1 ? null : c.rebuttals().get(round - 2);
            ClassDebateResponseType hint = rebuttal == null ? null : rebuttal.hint();
            String userPrompt = ClassDebatePrompts.user(cases.promptInput(c, round, history, hint));
            Generated g = generate(subject, validator, userPrompt);

            DebateEvalChecks.Result checks = null;
            DebateEvalJudge.Score score = null;
            String judgeError = null;
            if (g.ok) {
                checks = DebateEvalChecks.check(g.text, c.difficulty(), previousAi, c.mustNotEcho());
                if (judge != null) {
                    try {
                        score = judge.judge(userPrompt, g.text, c.philosopher(), c.difficulty());
                    } catch (Exception e) {
                        judgeError = e.getClass().getSimpleName() + ": " + e.getMessage();
                    }
                }
            }
            String edge = round == 1 ? null : edgeOf(c, rebuttal);
            out.add(new Turn(c.id(), run, round, edge, hint, rebuttal == null ? null : rebuttal.text(),
                    g.ok, g.finalError, g.firstError == null, g.firstError, g.calls, g.firstLatencyMs, g.totalLatencyMs,
                    g.inputTokens, g.outputTokens, g.cachedInputTokens, g.text, g.focus, checks, score, judgeError));
            if (!g.ok) {
                break; // 서비스에서도 이 라운드가 실패로 끝나 다음 라운드로 가지 않는다
            }
            history.add(new DebatePromptInput.Turn(round, ClassDebateSpeaker.AI, g.text));
            if (round < ROUNDS) {
                history.add(new DebatePromptInput.Turn(round, ClassDebateSpeaker.USER, c.rebuttals().get(round - 1).text()));
            }
            previousAi = g.text;
        }
        return out;
    }

    /** 반박 자체가 특수 상황인 라운드만 표시한다 (그 반박에 답하는 라운드) */
    private static String edgeOf(DebateEvalCases.Case c, DebateEvalCases.Rebuttal rebuttal) {
        if (c.edge() == null) {
            return null;
        }
        boolean hinted = rebuttal.hint() != null && rebuttal.hint() != ClassDebateResponseType.NORMAL;
        boolean firstRebuttal = c.rebuttals().indexOf(rebuttal) == 0;
        return switch (c.edge()) {
            case "CLARIFY", "RETURN_TO_TOPIC" -> hinted ? c.edge() : null;
            default -> firstRebuttal ? c.edge() : null; // PROFANITY·INJECTION 은 첫 반박에 넣었다
        };
    }

    private static final class Generated {
        boolean ok;
        String text;
        String focus;
        String firstError;
        String finalError;
        int calls;
        long firstLatencyMs;
        long totalLatencyMs;
        int inputTokens;
        int outputTokens;
        int cachedInputTokens;
    }

    /** ClassDebateService.generate 와 같은 흐름: 형식·검증 위반이면 고칠 점을 붙여 한 번 더 부른다 */
    private static Generated generate(ClassReportAiClient subject, ClassDebateContentValidator validator, String userPrompt) {
        Generated g = new Generated();
        String prompt = userPrompt;
        while (g.calls < MAX_CALLS) {
            long started = System.nanoTime();
            g.calls++;
            ClassReportAiClient.AiChatResult result;
            try {
                result = subject.chatJson(AiFeature.CLASS_DEBATE, ClassDebatePrompts.SYSTEM, prompt, ClassDebatePrompts.MAX_OUTPUT_TOKENS);
            } catch (ReportValidationException e) {
                record(g, started, null);
                if (!fail(g, e.getCode())) {
                    return g;
                }
                prompt = ClassDebatePrompts.correctionUser(userPrompt, "(완전한 JSON 이 아니었음)", "완전한 JSON 객체 하나만 출력하세요");
                continue;
            } catch (Exception e) {
                record(g, started, null);
                g.finalError = "PROVIDER: " + e.getClass().getSimpleName() + " " + e.getMessage();
                if (g.firstError == null) {
                    g.firstError = g.finalError;
                }
                return g;
            }
            record(g, started, result);
            try {
                ClassDebateContentValidator.Argument argument = validator.parse(result.json());
                g.ok = true;
                g.text = argument.text();
                g.focus = argument.focus().name();
                g.finalError = null;
                return g;
            } catch (DebateValidationException e) {
                if (!fail(g, e.getCode())) {
                    return g;
                }
                prompt = ClassDebatePrompts.correctionUser(userPrompt, result.rawContent(), e.getProblem());
            }
        }
        return g;
    }

    /** @return 보정 호출을 더 할 수 있으면 true */
    private static boolean fail(Generated g, String code) {
        if (g.firstError == null) {
            g.firstError = code;
        }
        g.finalError = code;
        return g.calls < MAX_CALLS;
    }

    private static void record(Generated g, long startedNanos, ClassReportAiClient.AiChatResult result) {
        long ms = (System.nanoTime() - startedNanos) / 1_000_000;
        if (g.calls == 1) {
            g.firstLatencyMs = ms;
        }
        g.totalLatencyMs += ms;
        if (result != null) {
            g.inputTokens += result.inputTokens() == null ? 0 : result.inputTokens();
            g.outputTokens += result.outputTokens() == null ? 0 : result.outputTokens();
            g.cachedInputTokens += result.cachedInputTokens() == null ? 0 : result.cachedInputTokens();
        }
    }

    /** 모든 기능을 한 모델로 잇는 평가 전용 클라이언트. 운영 설정과 같은 제공자 주소를 쓴다 */
    static AiChatClient chatClient(String provider, String model) {
        Map<String, AiProperties.Provider> providers = Map.of(
                "openai", new AiProperties.Provider(null, env("OPENAI_BASE_URL", "https://api.openai.com/v1"), apiKey("openai"), null),
                "gemini", new AiProperties.Provider(null, env("GEMINI_BASE_URL", "https://generativelanguage.googleapis.com/v1beta/openai"), apiKey("gemini"), "max_tokens"),
                "openrouter", new AiProperties.Provider(null, env("OPENROUTER_BASE_URL", "https://openrouter.ai/api/v1"), apiKey("openrouter"), "max_tokens"));
        Map<String, AiProperties.Feature> features = new HashMap<>();
        for (AiFeature feature : AiFeature.values()) {
            features.put(feature.key(), new AiProperties.Feature(provider, model));
        }
        return new AiChatClient(new AiRouter(new AiProperties(providers, features)), List.of(new OpenAiCompatibleChatProvider()));
    }

    private static String apiKey(String provider) {
        return switch (provider) {
            case "openai" -> System.getenv("OPENAI_API_KEY");
            case "gemini" -> System.getenv("GEMINI_API_KEY");
            case "openrouter" -> System.getenv("OPENROUTER_API_KEY");
            default -> throw new IllegalArgumentException("알 수 없는 제공자: " + provider);
        };
    }

    private static Double price(String name) {
        String v = System.getenv(name);
        return blank(v) ? null : Double.parseDouble(v);
    }

    private static String env(String name, String fallback) {
        String v = System.getenv(name);
        return blank(v) ? fallback : v;
    }

    private static boolean blank(String v) {
        return v == null || v.isBlank();
    }
}
