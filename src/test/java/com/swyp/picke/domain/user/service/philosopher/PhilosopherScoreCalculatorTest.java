package com.swyp.picke.domain.user.service.philosopher;

import static com.swyp.picke.domain.user.enums.PhilosopherType.KANT;
import static com.swyp.picke.domain.user.enums.PhilosopherType.MARX;
import static com.swyp.picke.domain.user.enums.PhilosopherType.NIETZSCHE;
import static com.swyp.picke.domain.user.enums.PhilosopherType.SOCRATES;
import static org.assertj.core.api.Assertions.assertThat;

import com.swyp.picke.domain.user.enums.PhilosopherType;
import com.swyp.picke.domain.user.enums.ValueAxis;
import com.swyp.picke.domain.user.service.philosopher.PhilosopherScoreCalculator.AxisCount;
import com.swyp.picke.domain.user.service.philosopher.PhilosopherScoreCalculator.OptionTags;
import com.swyp.picke.domain.user.service.philosopher.PhilosopherScoreCalculator.Response;
import com.swyp.picke.domain.user.service.philosopher.PhilosopherScoreCalculator.Result;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PhilosopherScoreCalculatorTest {

    @Test
    @DisplayName("B안: 고른 선택지 태그 +1, 고르지 않은 선택지에만 있는 태그는 반대 방향 +1")
    void unselectedTagCountsOppositeDirection() {
        // 고른 쪽 이성, 고르지 않은 쪽 관계 → 이성 +1, 개인 +1
        Result result = calc(List.of(response(Set.of(KANT), Set.of("이성"), Set.of("관계"))));

        assertThat(axis(result, ValueAxis.REASON)).isEqualTo(new AxisCount(1, 0));
        assertThat(axis(result, ValueAxis.INDIVIDUAL)).isEqualTo(new AxisCount(1, 0));
        assertThat(result.validCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("공통 태그는 반대로 세지 않고, 같은 축·방향은 응답당 1번만 센다")
    void commonTagIsNotInvertedAndSameDirectionCountsOnce() {
        // S=원칙, U=원칙 → 원칙 +1 만 (공통 태그)
        Result common = calc(List.of(response(Set.of(KANT), Set.of("원칙"), Set.of("원칙"))));
        assertThat(axis(common, ValueAxis.PRINCIPLE)).isEqualTo(new AxisCount(1, 0));

        // S=원칙, U=결과 → 직접 원칙 + 추론 원칙 → 응답당 1번
        Result same = calc(List.of(response(Set.of(KANT), Set.of("원칙"), Set.of("결과"))));
        assertThat(axis(same, ValueAxis.PRINCIPLE)).isEqualTo(new AxisCount(1, 0));
    }

    @Test
    @DisplayName("한 축 양쪽이 같이 잡히면 그 응답에서 그 축만 뺀다")
    void conflictingAxisIsExcluded() {
        // 고른 선택지 원본에 원칙·결과가 같이 있는 비정상 원본 → 원칙 축만 빼고 이성은 센다
        Result direct = calc(List.of(response(Set.of(KANT), Set.of("원칙", "결과", "이성"), Set.of())));
        assertThat(axis(direct, ValueAxis.PRINCIPLE)).isEqualTo(new AxisCount(0, 0));
        assertThat(axis(direct, ValueAxis.REASON)).isEqualTo(new AxisCount(1, 0));

        // 고르지 않은 선택지 원본에 원칙·결과가 같이 있으면 추론이 양쪽으로 갈린다 → 원칙 축만 빼고 이성은 센다
        Result inferred = calc(List.of(response(Set.of(KANT), Set.of("이성"), Set.of("원칙", "결과"))));
        assertThat(axis(inferred, ValueAxis.PRINCIPLE)).isEqualTo(new AxisCount(0, 0));
        assertThat(axis(inferred, ValueAxis.REASON)).isEqualTo(new AxisCount(1, 0));
    }

    @Test
    @DisplayName("선택지가 3개 이상인 배틀은 고른 선택지 태그만 센다")
    void multiOptionBattleCountsSelectedOnly() {
        Response response = new Response(
                new OptionTags(Set.of(KANT), Set.of("이성")),
                List.of(new OptionTags(Set.of(MARX), Set.of("관계")), new OptionTags(Set.of(NIETZSCHE), Set.of("변화"))));

        Result result = calc(List.of(response));

        assertThat(axis(result, ValueAxis.REASON)).isEqualTo(new AxisCount(1, 0));
        assertThat(axis(result, ValueAxis.INDIVIDUAL)).isEqualTo(new AxisCount(0, 0));
        assertThat(axis(result, ValueAxis.CHANGE)).isEqualTo(new AxisCount(0, 0));
    }

    @Test
    @DisplayName("고른 선택지에 철학자 태그가 없거나 축 기여가 없으면 유효 응답이 아니다")
    void invalidResponsesAreSkipped() {
        Result result = calc(List.of(
                response(Set.of(), Set.of("이성"), Set.of("감성")),
                response(Set.of(KANT), Set.of(), Set.of())));

        assertThat(result.validCount()).isZero();
        assertThat(result.revealed()).isFalse();
    }

    @Test
    @DisplayName("유효 5개 미만이면 유형을 정하지 않는다 (기존 잠금화면)")
    void notRevealedUnderThreshold() {
        Result result = calc(repeat(4, response(Set.of(KANT), Set.of("원칙"), Set.of("결과"))));

        assertThat(result.validCount()).isEqualTo(4);
        assertThat(result.type()).isNull();
        assertThat(result.top()).isNull();
    }

    @Test
    @DisplayName("기록이 없는 축은 비율이 없고(화면 50), 기록이 있는 축이 2개 미만이면 유사도를 쓰지 않는다")
    void missingAxisAndSimilarityOff() {
        Result result = calc(repeat(5, response(Set.of(KANT), Set.of("원칙"), Set.of())));

        assertThat(axis(result, ValueAxis.PRINCIPLE).ratio()).isEqualTo(100.0);
        assertThat(axis(result, ValueAxis.REASON).ratio()).isNull();
        assertThat(result.similarityOffReason()).isEqualTo("공통 축 2개 미만");
        assertThat(result.type()).isEqualTo(KANT);
    }

    @Test
    @DisplayName("처음 공개는 혼합 점수 1위, 기존 유형이 있으면 0.10 이상 차이 날 때만 바꾼다")
    void changeMarginApplies() {
        // 칸트 태그 3 : 니체 2 → 태그 비율 차이 0.2 (유사도 기여는 최대 ±0.15)
        List<Response> responses = new ArrayList<>();
        responses.addAll(repeat(3, response(Set.of(KANT), Set.of("원칙", "전통"), Set.of("결과", "변화"))));
        responses.addAll(repeat(2, response(Set.of(NIETZSCHE), Set.of("원칙", "전통"), Set.of("결과", "변화"))));

        Result first = PhilosopherScoreCalculator.calculate(responses, null);
        PhilosopherType top = first.top();
        assertThat(first.type()).isEqualTo(top);

        // 기존 유형이 1위와 0.10 미만 차이면 유지
        PhilosopherType close = Arrays.stream(PhilosopherType.values())
                .filter(p -> p != top && first.score().get(top) - first.score().get(p) < PhilosopherCalibration.CHANGE_MARGIN)
                .findFirst().orElse(null);
        if (close != null) {
            assertThat(PhilosopherScoreCalculator.calculate(responses, close).type()).isEqualTo(close);
        }
        // 0.10 이상 차이 나는 기존 유형은 1위로 바뀐다
        PhilosopherType far = Arrays.stream(PhilosopherType.values())
                .filter(p -> first.score().get(top) - first.score().get(p) >= PhilosopherCalibration.CHANGE_MARGIN)
                .findFirst().orElseThrow();
        assertThat(PhilosopherScoreCalculator.calculate(responses, far).type()).isEqualTo(top);
    }

    @Test
    @DisplayName("같은 입력이면 순서와 상관없이 같은 결과다")
    void deterministic() {
        List<Response> responses = new ArrayList<>(List.of(
                response(Set.of(KANT, SOCRATES), Set.of("원칙", "이성"), Set.of("결과")),
                response(Set.of(MARX), Set.of("구조", "변화"), Set.of("내면")),
                response(Set.of(NIETZSCHE), Set.of("개인"), Set.of("관계", "전통")),
                response(Set.of(KANT), Set.of("이상"), Set.of("현실")),
                response(Set.of(SOCRATES), Set.of("감성"), Set.of("이성"))));
        Result a = PhilosopherScoreCalculator.calculate(responses, null);
        java.util.Collections.reverse(responses);
        Result b = PhilosopherScoreCalculator.calculate(responses, null);

        assertThat(b.type()).isEqualTo(a.type());
        assertThat(b.axes()).isEqualTo(a.axes());
        assertThat(b.score()).isEqualTo(a.score());
    }

    private static Result calc(List<Response> responses) {
        return PhilosopherScoreCalculator.calculate(responses, null);
    }

    private static AxisCount axis(Result result, ValueAxis axis) {
        return result.axes().get(axis);
    }

    private static Response response(Set<PhilosopherType> philosophers, Set<String> selected, Set<String> other) {
        return new Response(new OptionTags(philosophers, selected), List.of(new OptionTags(Set.of(MARX), other)));
    }

    private static List<Response> repeat(int n, Response response) {
        return java.util.Collections.nCopies(n, response);
    }
}
