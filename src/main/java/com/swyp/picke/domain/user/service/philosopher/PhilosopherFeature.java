package com.swyp.picke.domain.user.service.philosopher;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 철학자 유형 유동화(PRD v1.1) 켜기·끄기.
 * 꺼져 있으면 기존 동작(처음 5개 투표로 한 번 정한 유형, 유형별 고정 그래프)을 그대로 쓴다.
 * 기존 사용자 일괄 전환을 마친 뒤 켠다.
 */
@Component
public class PhilosopherFeature {

    private final boolean dynamicEnabled;
    private final boolean notificationEnabled;

    public PhilosopherFeature(
            @Value("${picke.philosopher.dynamic-enabled:false}") boolean dynamicEnabled,
            @Value("${picke.philosopher.notification-enabled:false}") boolean notificationEnabled
    ) {
        this.dynamicEnabled = dynamicEnabled;
        this.notificationEnabled = notificationEnabled;
    }

    public boolean isDynamicEnabled() {
        return dynamicEnabled;
    }

    /** 유형 변경 앱 내 알림. 앱이 새 알림 종류(PHILOSOPHER_TYPE_CHANGED)를 처리한 뒤 켠다 */
    public boolean isNotificationEnabled() {
        return notificationEnabled;
    }
}
