package com.swyp.picke.global.infra.ai;

import java.time.Duration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** 제공자 호출용 RestClient. 기능마다 응답 대기 시간이 달라 호출할 때 만든다 */
public final class AiHttp {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);

    private AiHttp() {
    }

    public static RestClient restClient(Duration readTimeout) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(CONNECT_TIMEOUT);
        factory.setReadTimeout(readTimeout);
        return RestClient.builder().requestFactory(factory).build();
    }

    public static String bearer(AiRoute route) {
        String key = route.provider().apiKey();
        if (key == null || key.isBlank()) {
            throw new IllegalStateException("ai.providers." + route.providerName() + ".api-key 가 비어 있습니다");
        }
        return "Bearer " + key;
    }
}
