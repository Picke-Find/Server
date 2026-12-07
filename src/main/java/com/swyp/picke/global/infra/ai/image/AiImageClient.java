package com.swyp.picke.global.infra.ai.image;

import com.swyp.picke.global.infra.ai.AiFeature;
import com.swyp.picke.global.infra.ai.AiHttp;
import com.swyp.picke.global.infra.ai.AiRoute;
import com.swyp.picke.global.infra.ai.AiRouter;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/**
 * 이미지 한 장 생성 (OpenAI Images 형식).
 * 참고 이미지가 있으면 {base-url}/images/edits(이미지 + 프롬프트), 없으면 {base-url}/images/generations(프롬프트만)를 호출한다.
 */
@Component
public class AiImageClient {

    private final AiRouter router;
    private final String quality;
    private final String size;

    public AiImageClient(AiRouter router,
                         @Value("${ai.image.quality:medium}") String quality,
                         @Value("${ai.image.size:1024x1024}") String size) {
        this.router = router;
        this.quality = quality;
        this.size = size;
    }

    public byte[] generate(AiFeature feature, String prompt, List<AiImageInput> references) {
        AiRoute route = router.route(feature);
        try {
            Map<?, ?> response = references.isEmpty()
                    ? callGenerations(route, prompt)
                    : callEdits(route, prompt, references);
            return decodeFirstImage(response);
        } catch (HttpClientErrorException e) {
            if (e.getResponseBodyAsString().contains("moderation_blocked")) {
                throw new AiImageBlockedException("제공자 안전 필터가 이미지 생성을 거절했습니다.", e);
            }
            throw e;
        }
    }

    private Map<?, ?> callGenerations(AiRoute route, String prompt) {
        Map<String, Object> body = Map.of(
                "model", route.model(),
                "prompt", prompt,
                "n", 1,
                "size", size,
                "quality", quality);

        return client(route).post()
                .uri(route.url("/images/generations"))
                .header("Authorization", AiHttp.bearer(route))
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(Map.class);
    }

    private Map<?, ?> callEdits(AiRoute route, String prompt, List<AiImageInput> references) {
        MultipartBodyBuilder builder = new MultipartBodyBuilder();
        builder.part("model", route.model());
        builder.part("prompt", prompt);
        builder.part("n", "1");
        builder.part("size", size);
        builder.part("quality", quality);
        for (AiImageInput reference : references) {
            builder.part("image[]", new NamedByteArrayResource(reference.bytes(), reference.fileName()))
                    .contentType(reference.mediaType());
        }

        return client(route).post()
                .uri(route.url("/images/edits"))
                .header("Authorization", AiHttp.bearer(route))
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(builder.build())
                .retrieve()
                .body(Map.class);
    }

    private static RestClient client(AiRoute route) {
        return AiHttp.restClient(route.feature().readTimeout());
    }

    static byte[] decodeFirstImage(Map<?, ?> response) {
        if (response == null || !(response.get("data") instanceof List<?> data) || data.isEmpty()) {
            throw new IllegalStateException("이미지 응답에 data 가 없습니다.");
        }
        Object b64 = ((Map<?, ?>) data.get(0)).get("b64_json");
        if (!(b64 instanceof String encoded) || encoded.isBlank()) {
            throw new IllegalStateException("이미지 응답에 b64_json 이 없습니다.");
        }
        return Base64.getDecoder().decode(encoded);
    }

    /** multipart 파트로 보낼 때 파일명이 있어야 제공자가 파일로 인식한다. */
    private static class NamedByteArrayResource extends ByteArrayResource {
        private final String fileName;

        NamedByteArrayResource(byte[] bytes, String fileName) {
            super(bytes);
            this.fileName = fileName;
        }

        @Override
        public String getFilename() {
            return fileName;
        }
    }
}
