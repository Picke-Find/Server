package com.swyp.picke.domain.user.service.philosopher;

import com.swyp.picke.domain.user.enums.PhilosopherType;
import com.swyp.picke.domain.user.enums.ValueAxis;
import com.swyp.picke.domain.user.enums.ValueAxis.ValueDirection;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 철학자 유형·성향 그래프 계산 (PRD v1.1, 순수 계산).
 *
 * <p>그래프(B안, PRD 5.2): 응답마다 고른 선택지 S 와 고르지 않은 선택지 U 의 성향 태그를 본다.
 * <ol>
 *   <li>S 의 태그는 그 방향으로 +1</li>
 *   <li>U 에만 있는 태그는 같은 축의 반대 방향으로 +1. S·U 공통 태그는 반대로 세지 않는다</li>
 *   <li>같은 축·같은 방향은 응답당 1번만 센다</li>
 *   <li>한 축의 양쪽이 같이 잡히면 그 응답에서 그 축을 뺀다</li>
 *   <li>U 를 반대로 세는 것은 선택지가 2개인 배틀만. 3개 이상이면 S 만 센다</li>
 * </ol>
 * 축 비율 = 기준 방향(원칙·이성·개인·변화·내면·이상) 수 / 그 축 전체 수 × 100. 기록이 없는 축은 비율 없음(화면 50).
 *
 * <p>대표 유형(PRD 6장): S_p = T_p + 0.15 × C_p.
 * T_p 는 고른 선택지의 철학자 태그 비율, C_p 는 (사용자 비율 − μ_U) 와 (철학자 고정값 − μ_P) 의 코사인 유사도.
 * 기존 유형이 있으면 새 1위 점수가 기존 유형보다 0.10 이상 높을 때만 바꾼다.
 */
public final class PhilosopherScoreCalculator {

    private static final double EPS_TIE = 1e-9;
    private static final double EPS_NORM = 1e-8;

    private PhilosopherScoreCalculator() {
    }

    /** 한 선택지의 태그. 철학자 태그와 성향 태그 이름 */
    public record OptionTags(Set<PhilosopherType> philosophers, Set<String> valueTags) {
        public OptionTags {
            philosophers = philosophers == null ? Set.of() : Set.copyOf(philosophers);
            valueTags = valueTags == null ? Set.of() : Set.copyOf(valueTags);
        }
    }

    /** 일반 배틀 사후투표 1개: 고른 선택지와 같은 배틀의 나머지 선택지 */
    public record Response(OptionTags selected, List<OptionTags> others) {
        public Response {
            others = others == null ? List.of() : List.copyOf(others);
        }
    }

    /** 축별 기준 방향(positive)·반대 방향(negative) 수 */
    public record AxisCount(int positive, int negative) {
        public boolean hasEvidence() {
            return positive + negative > 0;
        }

        /** 기준 방향 비율 0~100. 기록이 없으면 null */
        public Double ratio() {
            return hasEvidence() ? 100.0 * positive / (positive + negative) : null;
        }
    }

    public record Result(
            int validCount,
            Map<ValueAxis, AxisCount> axes,
            Map<PhilosopherType, Double> tagRatio,
            Map<PhilosopherType, Double> similarity,
            Map<PhilosopherType, Double> score,
            /** 유사도를 쓰지 못한 이유. 썼으면 null */
            String similarityOffReason,
            /** 혼합 점수 1위 (문턱 적용 전). 5개 미만이면 null */
            PhilosopherType top,
            /** 문턱을 적용한 최종 유형. 5개 미만이면 null */
            PhilosopherType type
    ) {
        public boolean revealed() {
            return type != null;
        }
    }

    public static Result calculate(List<Response> responses, PhilosopherType current) {
        Map<ValueAxis, int[]> counts = new EnumMap<>(ValueAxis.class);
        for (ValueAxis axis : ValueAxis.values()) {
            counts.put(axis, new int[2]);
        }
        Map<PhilosopherType, Integer> philosopherCounts = new EnumMap<>(PhilosopherType.class);
        int philosopherTotal = 0;
        int validCount = 0;

        for (Response response : responses) {
            Contribution contribution = contributionOf(response);
            if (!contribution.valid()) {
                continue;
            }
            validCount++;
            contribution.directions().forEach((axis, direction) -> counts.get(axis)[direction > 0 ? 0 : 1]++);
            for (PhilosopherType philosopher : response.selected().philosophers()) {
                philosopherCounts.merge(philosopher, 1, Integer::sum);
            }
            philosopherTotal += response.selected().philosophers().size();
        }

        Map<ValueAxis, AxisCount> axes = new EnumMap<>(ValueAxis.class);
        counts.forEach((axis, c) -> axes.put(axis, new AxisCount(c[0], c[1])));

        Map<PhilosopherType, Double> tagRatio = new EnumMap<>(PhilosopherType.class);
        for (PhilosopherType philosopher : PhilosopherType.values()) {
            int count = philosopherCounts.getOrDefault(philosopher, 0);
            tagRatio.put(philosopher, philosopherTotal == 0 ? 0.0 : (double) count / philosopherTotal);
        }

        Map<PhilosopherType, Double> similarity = new EnumMap<>(PhilosopherType.class);
        String offReason = fillSimilarity(axes, similarity);

        Map<PhilosopherType, Double> score = new EnumMap<>(PhilosopherType.class);
        for (PhilosopherType philosopher : PhilosopherType.values()) {
            score.put(philosopher, tagRatio.get(philosopher)
                    + PhilosopherCalibration.SIMILARITY_WEIGHT * similarity.get(philosopher));
        }

        if (validCount < PhilosopherCalibration.REVEAL_THRESHOLD) {
            return new Result(validCount, axes, tagRatio, similarity, score, offReason, null, null);
        }
        PhilosopherType top = pick(score, tagRatio, null);
        PhilosopherType type = decide(score, tagRatio, current);
        return new Result(validCount, axes, tagRatio, similarity, score, offReason, top, type);
    }

    /** 응답 1개의 축 기여. 고른 선택지에 철학자 태그가 없거나 축 기여가 하나도 없으면 무효 */
    private record Contribution(boolean valid, Map<ValueAxis, Integer> directions) {
    }

    private static Contribution contributionOf(Response response) {
        Set<ValueDirection> selected = directionsOf(response.selected().valueTags());
        Set<ValueDirection> all = new LinkedHashSet<>(selected);
        if (response.others().size() == 1) {
            for (ValueDirection unselected : directionsOf(response.others().get(0).valueTags())) {
                if (!selected.contains(unselected)) {
                    all.add(new ValueDirection(unselected.axis(), -unselected.direction()));
                }
            }
        }

        Map<ValueAxis, Set<Integer>> byAxis = new EnumMap<>(ValueAxis.class);
        for (ValueDirection direction : all) {
            byAxis.computeIfAbsent(direction.axis(), axis -> new HashSet<>()).add(direction.direction());
        }
        Map<ValueAxis, Integer> directions = new EnumMap<>(ValueAxis.class);
        boolean conflict = false;
        for (Map.Entry<ValueAxis, Set<Integer>> entry : byAxis.entrySet()) {
            if (entry.getValue().size() == 1) {
                directions.put(entry.getKey(), entry.getValue().iterator().next());
            } else {
                conflict = true;
            }
        }
        boolean valid = !response.selected().philosophers().isEmpty() && (!directions.isEmpty() || conflict);
        return new Contribution(valid, directions);
    }

    private static Set<ValueDirection> directionsOf(Set<String> valueTags) {
        Set<ValueDirection> directions = new LinkedHashSet<>();
        for (String tag : valueTags) {
            ValueAxis.resolve(tag).ifPresent(directions::add);
        }
        return directions;
    }

    /** 기록이 있는 축만으로 코사인 유사도를 채운다. 쓸 수 없으면 모두 0 으로 두고 이유를 돌려준다 */
    private static String fillSimilarity(Map<ValueAxis, AxisCount> axes, Map<PhilosopherType, Double> similarity) {
        for (PhilosopherType philosopher : PhilosopherType.values()) {
            similarity.put(philosopher, 0.0);
        }
        List<ValueAxis> used = new ArrayList<>();
        for (ValueAxis axis : ValueAxis.values()) {
            if (axes.get(axis).hasEvidence()) {
                used.add(axis);
            }
        }
        if (used.size() < 2) {
            return "공통 축 2개 미만";
        }
        double[] user = new double[used.size()];
        for (int i = 0; i < used.size(); i++) {
            ValueAxis axis = used.get(i);
            user[i] = axes.get(axis).ratio() - PhilosopherCalibration.userMean(axis);
        }
        if (norm(user) < EPS_NORM) {
            return "사용자 벡터 영벡터";
        }
        for (PhilosopherType philosopher : PhilosopherType.values()) {
            double[] vector = new double[used.size()];
            for (int i = 0; i < used.size(); i++) {
                ValueAxis axis = used.get(i);
                vector[i] = philosopher.scoreOf(axis) - PhilosopherCalibration.philosopherMean(axis);
            }
            cosine(user, vector).ifPresent(c -> similarity.put(philosopher, c));
        }
        return null;
    }

    private static Optional<Double> cosine(double[] a, double[] b) {
        double na = norm(a);
        double nb = norm(b);
        if (na < EPS_NORM || nb < EPS_NORM) {
            return Optional.empty();
        }
        double dot = 0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
        }
        return Optional.of(dot / (na * nb));
    }

    private static double norm(double[] v) {
        double sum = 0;
        for (double x : v) {
            sum += x * x;
        }
        return Math.sqrt(sum);
    }

    /** 1위. 동점이면 기존 유형 → 태그 비율 높은 쪽 → enum 선언 순서 */
    private static PhilosopherType pick(Map<PhilosopherType, Double> score, Map<PhilosopherType, Double> tagRatio,
                                        PhilosopherType current) {
        double best = score.values().stream().mapToDouble(Double::doubleValue).max().orElse(0);
        List<PhilosopherType> tied = new ArrayList<>();
        for (PhilosopherType philosopher : PhilosopherType.values()) {
            if (best - score.get(philosopher) <= EPS_TIE) {
                tied.add(philosopher);
            }
        }
        if (current != null && tied.contains(current)) {
            return current;
        }
        tied.sort(Comparator.comparingDouble((PhilosopherType p) -> -tagRatio.get(p))
                .thenComparingInt(Enum::ordinal));
        return tied.get(0);
    }

    private static PhilosopherType decide(Map<PhilosopherType, Double> score, Map<PhilosopherType, Double> tagRatio,
                                          PhilosopherType current) {
        PhilosopherType top = pick(score, tagRatio, current);
        if (current == null || top == current) {
            return top;
        }
        if (score.get(top) - score.get(current) >= PhilosopherCalibration.CHANGE_MARGIN - EPS_TIE) {
            return top;
        }
        return current;
    }
}
