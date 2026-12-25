package com.swyp.picke.domain.user.service.philosopher;

import com.swyp.picke.domain.user.enums.PhilosopherType;
import com.swyp.picke.domain.user.enums.ValueAxis;
import java.util.Arrays;

/**
 * 철학자 유형·성향 그래프 계산 기준값 (PRD v1.1).
 * 값을 바꾸면 결과가 달라지므로 버전을 함께 올리고, 기획과 협의한 뒤에만 바꾼다 (PRD 2장).
 */
public final class PhilosopherCalibration {

    /** 계산 규칙 버전: B안(고르지 않은 선택지 태그를 반대 방향으로 센다) */
    public static final String ALGORITHM_VERSION = "v1.1-b";

    /** 사용자 평균 기준 버전: 2026-12-10 운영 dry run (B안, 유효 5개 이상 34명) */
    public static final String CALIBRATION_VERSION = "2026-12-10-b";

    /** 유효 사후투표가 이 개수 이상이어야 유형·그래프를 공개한다 */
    public static final int REVEAL_THRESHOLD = 5;

    /** S = 태그 비율 + WEIGHT × 성향 유사도 */
    public static final double SIMILARITY_WEIGHT = 0.15;

    /** 기존 유형이 있으면 새 1위와의 점수 차이가 이 값 이상일 때만 바꾼다 */
    public static final double CHANGE_MARGIN = 0.10;

    /** 사용자 평균 μ_U (축 순서 = ValueAxis 선언 순서) */
    private static final double[] USER_MEAN = {48.9475, 52.3081, 56.9205, 53.3399, 49.2261, 34.7520};

    /** 철학자 평균 μ_P: 10명 고정값의 축별 평균 */
    private static final double[] PHILOSOPHER_MEAN = Arrays.stream(ValueAxis.values())
            .mapToDouble(axis -> Arrays.stream(PhilosopherType.values()).mapToInt(p -> p.scoreOf(axis)).average().orElse(50))
            .toArray();

    private PhilosopherCalibration() {
    }

    public static double userMean(ValueAxis axis) {
        return USER_MEAN[axis.ordinal()];
    }

    public static double philosopherMean(ValueAxis axis) {
        return PHILOSOPHER_MEAN[axis.ordinal()];
    }
}
