package com.swyp.picke.global.infra.ai.image;

import org.springframework.http.MediaType;

/** 이미지 생성에 함께 보낼 참고 이미지 */
public record AiImageInput(byte[] bytes, String fileName, MediaType mediaType) {
}
