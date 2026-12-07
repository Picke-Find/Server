package com.swyp.picke.global.infra.ai.chat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.swyp.picke.global.infra.ai.AiFeature;
import com.swyp.picke.global.infra.ai.AiProviderType;
import com.swyp.picke.global.infra.ai.AiRoute;
import com.swyp.picke.global.infra.ai.AiRouter;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 도메인이 AI 채팅을 부르는 유일한 입구. 기능 이름만 넘기면 설정된 제공자·모델로 호출한다.
 * 도메인 코드는 제공자 주소·키·요청 형식을 알지 않는다.
 */
@Component
public class AiChatClient {

    private final AiRouter router;
    private final Map<AiProviderType, AiChatProvider> providers = new EnumMap<>(AiProviderType.class);
    private final ObjectMapper objectMapper = new ObjectMapper();

    public AiChatClient(AiRouter router, List<AiChatProvider> providers) {
        this.router = router;
        providers.forEach(provider -> this.providers.put(provider.type(), provider));
    }

    public AiChatResult chat(AiFeature feature, AiChatRequest request) {
        AiRoute route = router.route(feature);
        AiChatProvider provider = providers.get(route.provider().type());
        if (provider == null) {
            throw new IllegalStateException("채팅을 지원하지 않는 제공자 형식: " + route.provider().type());
        }
        return provider.chat(route, request);
    }

    /** JSON 으로 답하게 하고 파싱한 결과를 돌려준다. 파싱에 실패하면 예외 */
    public JsonNode chatJson(AiFeature feature, String systemPrompt, String userPrompt) throws Exception {
        AiChatResult result = chat(feature, AiChatRequest.json(systemPrompt, userPrompt, null));
        return objectMapper.readTree(result.content());
    }

    public String modelOf(AiFeature feature) {
        return router.modelOf(feature);
    }
}
