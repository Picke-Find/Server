package com.swyp.picke.domain.vote.event;

/** 일반 배틀 사후투표 저장 (클래스 투표는 보내지 않는다). 커밋 뒤 철학자 유형을 다시 계산한다 */
public record GeneralPostVoteCompletedEvent(Long userId) {
}
