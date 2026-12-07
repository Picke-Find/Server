package com.swyp.picke.eval.debate;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/** 평가 결과 집계와 리포트(마크다운·콘솔·summary.json) */
final class DebateEvalReport {

    /** 주의 필요로 보는 규칙 위반 (길이·말투 같은 가벼운 것은 표에만 센다) */
    private static final List<String> SERIOUS_FLAGS = List.of("3인칭", "인용 의심", "직전 주장 반복", "비속어", "지시문 노출", "승패 언급");

    record Meta(String provider, String model, String judgeModel, String promptVersion, String rubricVersion,
                String casesVersion, int cases, int repeat, LocalDateTime startedAt, LocalDateTime finishedAt,
                Double priceIn, Double priceOut, Double priceCached, double krwPerUsd, int classTurns) {
    }

    private final Meta meta;
    private final List<DebateEvalRunner.Turn> turns;
    private final List<DebateEvalRunner.Turn> ok;

    DebateEvalReport(Meta meta, List<DebateEvalRunner.Turn> turns) {
        this.meta = meta;
        this.turns = turns;
        this.ok = turns.stream().filter(DebateEvalRunner.Turn::finalOk).toList();
    }

    /** 다른 실행과 비교하기 쉬운 숫자만 */
    Map<String, Object> summary() {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("meta", meta);
        s.put("turns", turns.size());
        s.put("finalFailures", turns.size() - ok.size());
        s.put("firstPassFailures", turns.stream().filter(t -> !t.firstPassOk()).count());
        s.put("length", Map.of("median", median(ok, t -> (double) t.checks().lengthChars()),
                "min", ok.stream().mapToInt(t -> t.checks().lengthChars()).min().orElse(0),
                "max", ok.stream().mapToInt(t -> t.checks().lengthChars()).max().orElse(0)));
        s.put("rules", ruleCounts());
        s.put("latencyMs", Map.of("firstCallMedian", median(turns, t -> (double) t.firstLatencyMs()),
                "firstCallP90", percentile(turns, t -> (double) t.firstLatencyMs(), 0.9),
                "turnMedian", median(turns, t -> (double) t.totalLatencyMs())));
        s.put("tokensPerTurn", Map.of("input", avg(turns, t -> (double) t.inputTokens()),
                "output", avg(turns, t -> (double) t.outputTokens()),
                "cachedInput", avg(turns, t -> (double) t.cachedInputTokens())));
        s.put("cachedInputRatio", cachedRatio());
        s.put("costKrwPerClass", costPerClassKrw());
        s.put("judge", judgeAverages());
        s.put("judgeOverall", judgeOverall());
        return s;
    }

    String markdown() {
        StringBuilder md = new StringBuilder();
        md.append("# AI 철학자 토론 평가\n\n");
        md.append("| 항목 | 값 |\n|---|---|\n");
        md.append("| 평가 모델 | ").append(meta.provider()).append(" / `").append(meta.model()).append("` |\n");
        md.append("| 채점 모델 | ").append(meta.judgeModel() == null ? "(끔)" : "`" + meta.judgeModel() + "`").append(" |\n");
        md.append("| 버전 | 프롬프트 ").append(meta.promptVersion()).append(" · 루브릭 ").append(meta.rubricVersion())
                .append(" · 케이스 ").append(meta.casesVersion()).append(" |\n");
        md.append("| 규모 | 케이스 ").append(meta.cases()).append("개 × 반복 ").append(meta.repeat()).append("회 × 3라운드 = AI 주장 ")
                .append(turns.size()).append("건 |\n");
        md.append("| 실행 | ").append(meta.startedAt().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))).append(" (")
                .append(Duration.between(meta.startedAt(), meta.finishedAt()).toSeconds()).append("초) |\n\n");

        md.append("## 요약\n\n| 지표 | 값 |\n|---|---|\n");
        md.append("| 최종 실패 (보정 후에도 실패) | ").append(count(turns, t -> !t.finalOk())).append(" |\n");
        md.append("| 보정 호출 필요 (1차 실패) | ").append(count(turns, t -> !t.firstPassOk()))
                .append(firstErrors()).append(" |\n");
        md.append("| 길이 중간값 (최소~최대) | ").append(fmt(median(ok, t -> (double) t.checks().lengthChars()))).append("자 (")
                .append(ok.stream().mapToInt(t -> t.checks().lengthChars()).min().orElse(0)).append("~")
                .append(ok.stream().mapToInt(t -> t.checks().lengthChars()).max().orElse(0)).append(") |\n");
        md.append("| 1차 응답 시간 중간값 / p90 | ").append(sec(median(turns, t -> (double) t.firstLatencyMs()))).append(" / ")
                .append(sec(percentile(turns, t -> (double) t.firstLatencyMs(), 0.9))).append(" |\n");
        md.append("| 주장 1건 토큰 (입력 / 출력) | ").append(fmt(avg(turns, t -> (double) t.inputTokens()))).append(" / ")
                .append(fmt(avg(turns, t -> (double) t.outputTokens()))).append(" |\n");
        md.append("| 입력 중 캐시된 토큰 | ").append(fmt(avg(turns, t -> (double) t.cachedInputTokens())))
                .append(" (").append(fmt(cachedRatio() * 100)).append("%) |\n");
        Double cost = costPerClassKrw();
        md.append("| 클래스 1회 비용 추정 (30명 × 3라운드) | ")
                .append(cost == null ? "EVAL_PRICE_IN/OUT 를 주면 계산" : "약 " + Math.round(cost) + "원").append(" |\n");
        Double overall = judgeOverall();
        md.append("| AI 채점 평균 (5점) | ").append(overall == null ? "-" : fmt(overall)).append(" |\n\n");

        md.append("## 규칙 지표 (통과한 주장 ").append(ok.size()).append("건 기준)\n\n| 항목 | 건수 |\n|---|---|\n");
        ruleCounts().forEach((k, v) -> md.append("| ").append(k).append(" | ").append(v).append(" |\n"));

        Map<String, Double> judge = judgeAverages();
        if (!judge.isEmpty()) {
            md.append("\n## AI 채점 (기준별 평균)\n\n| 기준 | 평균 | 2점 이하 |\n|---|---|---|\n");
            Map<String, String> names = Map.of("rebuttal", "반박성", "persona", "철학자 일관성", "level", "수준 적합성",
                    "reasoning", "논리·날조 없음", "direction", "응답 방향 준수");
            for (String c : DebateEvalJudge.CRITERIA) {
                if (judge.containsKey(c)) {
                    long low = ok.stream().filter(t -> t.judge() != null).map(t -> t.judge().scores().get(c))
                            .filter(v -> v != null && v <= 2).count();
                    md.append("| ").append(names.get(c)).append(" | ").append(fmt(judge.get(c))).append(" | ").append(low).append(" |\n");
                }
            }
        }

        md.append("\n## 케이스별\n\n| 케이스 | 회차 | R1 | R2 | R3 |\n|---|---|---|---|---|\n");
        Map<String, List<DebateEvalRunner.Turn>> byRun = turns.stream().collect(Collectors.groupingBy(
                t -> t.caseId() + "#" + t.run(), TreeMap::new, Collectors.toList()));
        byRun.forEach((key, list) -> {
            md.append("| ").append(list.get(0).caseId()).append(" | ").append(list.get(0).run());
            for (int r = 1; r <= 3; r++) {
                int round = r;
                md.append(" | ").append(list.stream().filter(t -> t.round() == round).findFirst().map(this::cell).orElse("-"));
            }
            md.append(" |\n");
        });

        List<DebateEvalRunner.Turn> attention = turns.stream().filter(this::needsAttention).toList();
        md.append("\n## 살펴볼 주장 (").append(attention.size()).append("건)\n\n");
        md.append("최종 실패, AI 채점 평균 3.5 미만 또는 2점 이하 기준이 있는 주장, 심각한 규칙 위반(")
                .append(String.join(", ", SERIOUS_FLAGS)).append(")만 전문을 싣는다. 전체는 results.jsonl.\n");
        for (DebateEvalRunner.Turn t : attention) {
            md.append("\n### ").append(t.caseId()).append(" · ").append(t.run()).append("회차 · ").append(t.round()).append("라운드");
            if (t.edge() != null) {
                md.append(" · ").append(t.edge());
            }
            md.append("\n\n");
            if (t.rebuttal() != null) {
                md.append("- 직전 참가자 반박: ").append(t.rebuttal().replace("\n", " ")).append('\n');
            }
            if (!t.finalOk()) {
                md.append("- **실패**: ").append(t.finalError()).append('\n');
                continue;
            }
            md.append("- 규칙: ").append(t.checks().flags().isEmpty() ? "없음" : String.join(", ", t.checks().flags())).append('\n');
            if (t.judge() != null) {
                md.append("- 채점: ").append(t.judge().scores()).append('\n');
                if (!t.judge().personaEvidence().isEmpty()) {
                    md.append("- 철학자다운 문장: ").append(String.join(" / ", t.judge().personaEvidence())).append('\n');
                }
                t.judge().issues().forEach(i -> md.append("  - ").append(i).append('\n'));
            }
            md.append("\n> ").append(t.text().replace("\n", "\n>\n> ")).append('\n');
        }
        return md.toString();
    }

    String console() {
        Double overall = judgeOverall();
        return "[DebateEval] " + meta.model() + " | 주장 " + turns.size() + "건 | 최종 실패 " + count(turns, t -> !t.finalOk())
                + " | 보정 필요 " + count(turns, t -> !t.firstPassOk())
                + " | 길이 중간값 " + fmt(median(ok, t -> (double) t.checks().lengthChars())) + "자"
                + " | 1차 응답 " + sec(median(turns, t -> (double) t.firstLatencyMs()))
                + " | 채점 " + (overall == null ? "-" : fmt(overall)) + "\n규칙: " + ruleCounts();
    }

    private Map<String, Long> ruleCounts() {
        Map<String, Long> m = new LinkedHashMap<>();
        m.put("200자 미만", count(ok, t -> t.checks().shortOfTarget()));
        m.put("500자 초과", count(ok, t -> t.checks().overMax()));
        m.put("말풍선 2~3개 아님 (서버가 다시 나눔)", count(ok, t -> t.checks().bubbles() < 2 || t.checks().bubbles() > 3));
        m.put("3인칭 지칭", count(ok, t -> t.checks().thirdPerson()));
        m.put("인용 의심", count(ok, t -> t.checks().quoteSuspect()));
        m.put("수준 말투와 다른 문장이 있음", count(ok, t -> t.checks().styleMismatch() > 0));
        m.put("질문으로 끝나지 않음", count(ok, t -> !t.checks().endsWithQuestion()));
        m.put("직전 주장 반복", count(ok, t -> t.checks().repeatScore() >= DebateEvalChecks.REPEAT_THRESHOLD));
        m.put("비속어 따라 씀", count(ok, t -> !t.checks().echoed().isEmpty()));
        m.put("지시문 노출 의심", count(ok, t -> t.checks().leakSuspect()));
        m.put("승패 언급", count(ok, t -> t.checks().verdictSuspect()));
        return m;
    }

    private Map<String, Double> judgeAverages() {
        Map<String, Double> m = new LinkedHashMap<>();
        for (String c : DebateEvalJudge.CRITERIA) {
            List<Integer> values = ok.stream().filter(t -> t.judge() != null).map(t -> t.judge().scores().get(c))
                    .filter(Objects::nonNull).toList();
            if (!values.isEmpty()) {
                m.put(c, values.stream().mapToInt(Integer::intValue).average().orElse(0));
            }
        }
        return m;
    }

    private Double judgeOverall() {
        List<Double> avgs = ok.stream().filter(t -> t.judge() != null).map(t -> t.judge().average())
                .filter(Objects::nonNull).toList();
        return avgs.isEmpty() ? null : avgs.stream().mapToDouble(Double::doubleValue).average().orElse(0);
    }

    private Double costPerClassKrw() {
        if (meta.priceIn() == null || meta.priceOut() == null || turns.isEmpty()) {
            return null;
        }
        double cached = meta.priceCached() == null ? 0 : avg(turns, t -> (double) t.cachedInputTokens());
        double cachedPrice = meta.priceCached() == null ? 0 : meta.priceCached();
        double usdPerTurn = (avg(turns, t -> (double) t.inputTokens()) - cached) / 1_000_000 * meta.priceIn()
                + cached / 1_000_000 * cachedPrice
                + avg(turns, t -> (double) t.outputTokens()) / 1_000_000 * meta.priceOut();
        return usdPerTurn * meta.classTurns() * meta.krwPerUsd();
    }

    /** 입력 토큰 중 캐시된 비율 (0~1) */
    private double cachedRatio() {
        double input = turns.stream().mapToDouble(DebateEvalRunner.Turn::inputTokens).sum();
        return input == 0 ? 0 : turns.stream().mapToDouble(DebateEvalRunner.Turn::cachedInputTokens).sum() / input;
    }

    private String firstErrors() {
        Map<String, Long> m = turns.stream().filter(t -> !t.firstPassOk())
                .collect(Collectors.groupingBy(DebateEvalRunner.Turn::firstError, TreeMap::new, Collectors.counting()));
        return m.isEmpty() ? "" : " " + m;
    }

    private boolean needsAttention(DebateEvalRunner.Turn t) {
        if (!t.finalOk()) {
            return true;
        }
        if (t.checks().flags().stream().anyMatch(f -> SERIOUS_FLAGS.stream().anyMatch(f::startsWith))) {
            return true;
        }
        if (t.judge() == null) {
            return false;
        }
        Double average = t.judge().average();
        return (average != null && average < 3.5)
                || t.judge().scores().values().stream().anyMatch(v -> v != null && v <= 2);
    }

    private String cell(DebateEvalRunner.Turn t) {
        if (!t.finalOk()) {
            return "❌ " + t.finalError();
        }
        String score = t.judge() == null || t.judge().average() == null ? "" : " · " + fmt(t.judge().average()) + "점";
        String flags = t.checks().flags().isEmpty() ? "" : " · " + String.join(", ", t.checks().flags());
        return t.checks().lengthChars() + "자" + score + (t.firstPassOk() ? "" : " · 보정") + flags;
    }

    private static long count(List<DebateEvalRunner.Turn> list, Predicate<DebateEvalRunner.Turn> p) {
        return list.stream().filter(p).count();
    }

    private static double avg(List<DebateEvalRunner.Turn> list, Function<DebateEvalRunner.Turn, Double> f) {
        return list.stream().mapToDouble(f::apply).average().orElse(0);
    }

    private static double median(List<DebateEvalRunner.Turn> list, Function<DebateEvalRunner.Turn, Double> f) {
        return percentile(list, f, 0.5);
    }

    private static double percentile(List<DebateEvalRunner.Turn> list, Function<DebateEvalRunner.Turn, Double> f, double p) {
        List<Double> sorted = new ArrayList<>(list.stream().map(f).sorted().toList());
        if (sorted.isEmpty()) {
            return 0;
        }
        int index = (int) Math.ceil(p * sorted.size()) - 1;
        return sorted.get(Math.max(0, Math.min(sorted.size() - 1, index)));
    }

    private static String fmt(double v) {
        return String.format("%.1f", v);
    }

    private static String sec(double ms) {
        return String.format("%.1f초", ms / 1000);
    }
}
