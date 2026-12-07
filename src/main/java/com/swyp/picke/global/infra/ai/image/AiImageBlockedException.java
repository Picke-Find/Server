package com.swyp.picke.global.infra.ai.image;

/** 제공자 안전 필터가 이미지 생성을 거절했을 때. 프롬프트를 바꾸지 않으면 다시 시도해도 같은 결과다 */
public class AiImageBlockedException extends RuntimeException {

    public AiImageBlockedException(String message, Throwable cause) {
        super(message, cause);
    }
}
