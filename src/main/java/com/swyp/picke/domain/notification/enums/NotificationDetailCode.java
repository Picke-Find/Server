package com.swyp.picke.domain.notification.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum NotificationDetailCode {

    // CONTENT (1~3, 6~7)
    NEW_BATTLE(1, NotificationCategory.CONTENT, "새로운 배틀이 시작되었어요"),
    VOTE_RESULT(2, NotificationCategory.CONTENT, "투표 결과가 나왔어요"),
    CREDIT_EARNED(3, NotificationCategory.CONTENT, "포인트 적립"),
    COMMENT_LIKE(6, NotificationCategory.CONTENT, "내 답글에 좋아요가 달렸어요"),
    NEW_COMMENT(7, NotificationCategory.CONTENT, "내 답글에 댓글이 달렸어요"),
    /** 철학자 유형 변경 (PRD v1.1 8장). referenceId = philosopher_type_histories.id. 누르면 내 철학자 결과 화면 */
    PHILOSOPHER_TYPE_CHANGED(9, NotificationCategory.CONTENT, "나의 철학자 유형"),

    // NOTICE (4)
    POLICY_CHANGE(4, NotificationCategory.NOTICE, "공지사항"),

    // EVENT (5)
    PROMOTION(5, NotificationCategory.EVENT, "이벤트"),

    // NOTICE (8)
    DAILY_MESSAGE(8, NotificationCategory.NOTICE, "오늘의 알림");

    private final int code;
    private final NotificationCategory category;
    private final String defaultTitle;
}
