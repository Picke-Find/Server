package com.swyp.picke.global.infra.ai;

import java.time.Duration;

/**
 * 서버에서 AI 를 쓰는 기능 목록. 기능마다 어떤 제공자·모델을 쓸지는 {@code ai.features.<key>} 설정으로 고른다.
 * 새 AI 기능을 붙일 때는 여기에 항목을 추가하고 application.yml 에 같은 key 로 제공자·모델을 적는다.
 * 프롬프트는 응답을 읽는 코드와 함께 각 도메인에 둔다.
 */
public enum AiFeature {

    /** 배틀 자동 등록 시 선택지별 관점 초안 (domain/perspective) */
    PERSPECTIVE_GENERATION("perspective-generation", Duration.ofSeconds(15)),
    /** 일반 배틀 관점 검수 APPROVE/REJECT (domain/perspective) */
    PERSPECTIVE_MODERATION("perspective-moderation", Duration.ofSeconds(10)),
    /** 배틀 대본 감정 톤·발화자 입장·오프닝 요약 (domain/battle/parser) */
    BATTLE_SCRIPT("battle-script", Duration.ofSeconds(30)),
    /** 썸네일 장면 묘사 (domain/battle/thumbnail) */
    THUMBNAIL_SCENE("thumbnail-scene", Duration.ofSeconds(30)),
    /** 썸네일 이미지 생성. 이미지 API 를 쓴다 (domain/battle/thumbnail) */
    THUMBNAIL_IMAGE("thumbnail-image", Duration.ofSeconds(180)),
    /** 클래스 주제 후보 추천·검증 (domain/classroom/topic) */
    CLASS_TOPIC("class-topic", Duration.ofSeconds(45)),
    /** 참가자 반박 입력 분류 (domain/classroom/debate) */
    DEBATE_INPUT_CLASSIFY("debate-input-classify", Duration.ofSeconds(45)),
    /** AI 철학자 반박 (domain/classroom/debate) */
    CLASS_DEBATE("class-debate", Duration.ofSeconds(45)),
    /** 클래스 인사이트 (domain/classroom/report) */
    CLASS_INSIGHT("class-insight", Duration.ofSeconds(45)),
    /** 개인 리포트 (domain/classroom/report) */
    MEMBER_REPORT("member-report", Duration.ofSeconds(45)),
    /** 클래스 글 유해성 검열. 검열 API 를 쓴다 (domain/classroom/debate) */
    CONTENT_MODERATION("content-moderation", Duration.ofSeconds(10));

    private final String key;
    private final Duration readTimeout;

    AiFeature(String key, Duration readTimeout) {
        this.key = key;
        this.readTimeout = readTimeout;
    }

    /** application.yml 의 {@code ai.features} 아래 이름 */
    public String key() {
        return key;
    }

    /** 제공자 응답을 기다리는 최대 시간 */
    public Duration readTimeout() {
        return readTimeout;
    }
}
