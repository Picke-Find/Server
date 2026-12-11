package com.swyp.picke.domain.user.entity;

import com.swyp.picke.domain.user.enums.PhilosopherType;
import com.swyp.picke.domain.user.enums.PhilosopherTypeTrigger;
import com.swyp.picke.domain.user.service.philosopher.PhilosopherCalibration;
import com.swyp.picke.global.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 철학자 유형 변경 이력 (PRD v1.1 7장). 저장된 유형이 바뀔 때마다 1행.
 * 처음 공개(before null)·잠금(after null)도 남기지만, 앱 내 알림은 A → B 변경에만 보낸다 (8장).
 */
@Getter
@Entity
@Table(name = "philosopher_type_histories",
        indexes = @Index(name = "idx_philosopher_type_histories_user", columnList = "user_id"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PhilosopherTypeHistory extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(name = "before_type")
    private PhilosopherType beforeType;

    @Enumerated(EnumType.STRING)
    @Column(name = "after_type")
    private PhilosopherType afterType;

    @Enumerated(EnumType.STRING)
    @Column(name = "trigger_type", nullable = false, length = 20)
    private PhilosopherTypeTrigger trigger;

    @Column(name = "valid_count", nullable = false)
    private int validCount;

    @Column(name = "algorithm_version", nullable = false, length = 20)
    private String algorithmVersion;

    @Column(name = "calibration_version", nullable = false, length = 20)
    private String calibrationVersion;

    /** 앱 내 알림을 만든 시각. 알림 대상이 아니거나 아직 보내지 않았으면 null */
    @Column(name = "notified_at")
    private LocalDateTime notifiedAt;

    public static PhilosopherTypeHistory of(User user, PhilosopherType before, PhilosopherType after,
                                            PhilosopherTypeTrigger trigger, int validCount) {
        PhilosopherTypeHistory history = new PhilosopherTypeHistory();
        history.user = user;
        history.beforeType = before;
        history.afterType = after;
        history.trigger = trigger;
        history.validCount = validCount;
        history.algorithmVersion = PhilosopherCalibration.ALGORITHM_VERSION;
        history.calibrationVersion = PhilosopherCalibration.CALIBRATION_VERSION;
        return history;
    }

    /** A → B 로 실제 바뀐 경우만 알림 대상 (처음 공개·잠금 제외) */
    public boolean isNotifiable() {
        return beforeType != null && afterType != null && beforeType != afterType;
    }

    public void markNotified(LocalDateTime now) {
        this.notifiedAt = now;
    }
}
