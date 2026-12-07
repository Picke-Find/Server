package com.swyp.picke.global.infra.ai.moderation;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.swyp.picke.global.infra.ai.AiProperties;
import com.swyp.picke.global.infra.ai.AiRouter;
import com.swyp.picke.global.infra.ai.AiTestSupport;
import com.swyp.picke.global.infra.ai.AiTestSupport.FakeProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AiModerationClientTest {

    @Test
    @DisplayName("검열 API 로 보내고 걸린 범주 이름만 돌려준다")
    void returnsFlaggedCategories() throws Exception {
        String response = """
                {"results":[{"flagged":true,"categories":{"harassment":true,"violence":false,"harassment/threatening":true}}]}
                """;
        try (FakeProvider server = new FakeProvider(response)) {
            AiProperties properties = AiTestSupport.properties("openai",
                    new AiProperties.Provider(null, server.baseUrl(), "secret", null), "omni-moderation-latest");
            AiModerationClient client = new AiModerationClient(new AiRouter(properties));

            assertThat(client.flaggedCategories("나쁜 말"))
                    .containsExactlyInAnyOrder("harassment", "harassment/threatening");
            assertThat(server.path.get()).isEqualTo("/v1/moderations");
            assertThat(new ObjectMapper().readTree(server.body.get()).path("model").asText())
                    .isEqualTo("omni-moderation-latest");
        }
    }
}
