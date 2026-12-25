package com.swyp.picke.domain.user.entity;

import com.swyp.picke.domain.user.enums.PhilosopherType;
import com.swyp.picke.domain.user.enums.ValueAxis;
import com.swyp.picke.domain.user.service.philosopher.PhilosopherCalibration;
import com.swyp.picke.domain.user.service.philosopher.PhilosopherScoreCalculator;
import com.swyp.picke.domain.user.service.philosopher.PhilosopherScoreCalculator.AxisCount;
import com.swyp.picke.global.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.Map;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 사용자별 철학자 유형·성향 그래프 계산 결과 (PRD v1.1 7장).
 * 일반 배틀 사후투표 전체로 다시 계산한 값을 덮어쓴다. 원본(투표·선택지 태그)은 건드리지 않는다.
 * 화면에 보이는 현재 유형은 user_profiles.philosopher_type 이고, 여기 type 은 마지막 계산이 정한 유형이다.
 */
@Getter
@Entity
@Table(name = "user_philosopher_results")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserPhilosopherResult extends BaseEntity {

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    /** 유효 사후투표 수. 서버 내부 판정용 (화면에 보이지 않음) */
    @Column(name = "valid_count", nullable = false)
    private int validCount;

    /** 문턱을 적용한 유형. 유효 5개 미만이면 null */
    @Enumerated(EnumType.STRING)
    @Column(name = "philosopher_type")
    private PhilosopherType philosopherType;

    /** 문턱 적용 전 혼합 점수 1위 (진단용) */
    @Enumerated(EnumType.STRING)
    @Column(name = "top_philosopher_type")
    private PhilosopherType topPhilosopherType;

    @Column(name = "principle_count", nullable = false)
    private int principleCount;
    @Column(name = "result_count", nullable = false)
    private int resultCount;
    @Column(name = "reason_count", nullable = false)
    private int reasonCount;
    @Column(name = "emotion_count", nullable = false)
    private int emotionCount;
    @Column(name = "individual_count", nullable = false)
    private int individualCount;
    @Column(name = "relation_count", nullable = false)
    private int relationCount;
    @Column(name = "change_count", nullable = false)
    private int changeCount;
    @Column(name = "tradition_count", nullable = false)
    private int traditionCount;
    @Column(name = "inner_count", nullable = false)
    private int innerCount;
    @Column(name = "structure_count", nullable = false)
    private int structureCount;
    @Column(name = "ideal_count", nullable = false)
    private int idealCount;
    @Column(name = "reality_count", nullable = false)
    private int realityCount;

    /** 유사도를 쓰지 못한 이유 (진단용). 썼으면 null */
    @Column(name = "similarity_off_reason", length = 50)
    private String similarityOffReason;

    @Column(name = "algorithm_version", nullable = false, length = 20)
    private String algorithmVersion;

    @Column(name = "calibration_version", nullable = false, length = 20)
    private String calibrationVersion;

    @Column(name = "calculated_at", nullable = false)
    private LocalDateTime calculatedAt;

    public static UserPhilosopherResult of(User user, PhilosopherScoreCalculator.Result result, LocalDateTime now) {
        UserPhilosopherResult entity = new UserPhilosopherResult();
        entity.user = user;
        entity.apply(result, now);
        return entity;
    }

    public void apply(PhilosopherScoreCalculator.Result result, LocalDateTime now) {
        this.validCount = result.validCount();
        this.philosopherType = result.type();
        this.topPhilosopherType = result.top();
        Map<ValueAxis, AxisCount> axes = result.axes();
        this.principleCount = axes.get(ValueAxis.PRINCIPLE).positive();
        this.resultCount = axes.get(ValueAxis.PRINCIPLE).negative();
        this.reasonCount = axes.get(ValueAxis.REASON).positive();
        this.emotionCount = axes.get(ValueAxis.REASON).negative();
        this.individualCount = axes.get(ValueAxis.INDIVIDUAL).positive();
        this.relationCount = axes.get(ValueAxis.INDIVIDUAL).negative();
        this.changeCount = axes.get(ValueAxis.CHANGE).positive();
        this.traditionCount = axes.get(ValueAxis.CHANGE).negative();
        this.innerCount = axes.get(ValueAxis.INNER).positive();
        this.structureCount = axes.get(ValueAxis.INNER).negative();
        this.idealCount = axes.get(ValueAxis.IDEAL).positive();
        this.realityCount = axes.get(ValueAxis.IDEAL).negative();
        this.similarityOffReason = result.similarityOffReason();
        this.algorithmVersion = PhilosopherCalibration.ALGORITHM_VERSION;
        this.calibrationVersion = PhilosopherCalibration.CALIBRATION_VERSION;
        this.calculatedAt = now;
    }

    public Map<ValueAxis, AxisCount> axes() {
        Map<ValueAxis, AxisCount> axes = new EnumMap<>(ValueAxis.class);
        axes.put(ValueAxis.PRINCIPLE, new AxisCount(principleCount, resultCount));
        axes.put(ValueAxis.REASON, new AxisCount(reasonCount, emotionCount));
        axes.put(ValueAxis.INDIVIDUAL, new AxisCount(individualCount, relationCount));
        axes.put(ValueAxis.CHANGE, new AxisCount(changeCount, traditionCount));
        axes.put(ValueAxis.INNER, new AxisCount(innerCount, structureCount));
        axes.put(ValueAxis.IDEAL, new AxisCount(idealCount, realityCount));
        return axes;
    }
}
