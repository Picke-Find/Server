package com.swyp.picke.global.infra.ai;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/** 제공자 대신 응답하는 로컬 HTTP 서버와 설정 도우미 */
public final class AiTestSupport {

    private AiTestSupport() {
    }

    /** 받은 요청(경로·헤더·본문)을 남기고 정해 둔 응답을 돌려주는 서버 */
    public static final class FakeProvider implements AutoCloseable {
        public final AtomicReference<String> path = new AtomicReference<>();
        public final AtomicReference<String> authorization = new AtomicReference<>();
        public final AtomicReference<String> body = new AtomicReference<>();
        private final HttpServer server;

        public FakeProvider(String responseJson) throws IOException {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                path.set(exchange.getRequestURI().getPath());
                authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
                body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                byte[] bytes = responseJson.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(bytes);
                }
            });
            server.start();
        }

        public String baseUrl() {
            return "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
        }

        @Override
        public void close() {
            server.stop(0);
        }
    }

    /** 모든 기능을 같은 제공자·모델로 잇는 설정 */
    public static AiProperties properties(String providerName, AiProperties.Provider provider, String model) {
        Map<String, AiProperties.Feature> features = new HashMap<>();
        for (AiFeature feature : AiFeature.values()) {
            features.put(feature.key(), new AiProperties.Feature(providerName, model));
        }
        return new AiProperties(Map.of(providerName, provider), features);
    }
}
