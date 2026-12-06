package com.swyp.picke.global.common.exception;

import lombok.Getter;

@Getter
public class CustomException extends RuntimeException {

    private final ErrorCode errorCode;

    /** 로그에서 원인을 바로 알 수 있도록 메시지를 "에러코드 메시지" 로 채운다. 응답 본문은 GlobalExceptionHandler 가 만든다. */
    public CustomException(ErrorCode errorCode) {
        super(errorCode.getCode() + " " + errorCode.getMessage());
        this.errorCode = errorCode;
    }
}
