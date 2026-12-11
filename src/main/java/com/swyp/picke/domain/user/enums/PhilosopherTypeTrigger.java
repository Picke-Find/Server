package com.swyp.picke.domain.user.enums;

/** 철학자 유형이 바뀐 원인 */
public enum PhilosopherTypeTrigger {
    /** 일반 배틀 사후투표 */
    POST_VOTE,
    /** 기존 사용자 일괄 전환 (관리자 실행) */
    MIGRATION
}
