package com.swyp.picke.domain.classroom.service.topic;

import static org.assertj.core.api.Assertions.assertThat;

import com.swyp.picke.domain.classroom.service.report.ClassReportAiClient;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AiUsageTest {

    @Test
    @DisplayName("보정 호출까지 입력·출력·캐시 토큰을 합산하고, 캐시 정보가 없는 호출은 건너뛴다 (#787)")
    void sumsCachedInputTokens() {
        AiUsage usage = new AiUsage();
        usage.add(new ClassReportAiClient.AiChatResult(Map.of(), "{}", 2000, 180, 1536));
        usage.add(new ClassReportAiClient.AiChatResult(Map.of(), "{}", 2100, 170)); // 캐시 정보 없음
        usage.addCall(); // 제공자 오류로 토큰이 없는 호출

        assertThat(usage.calls()).isEqualTo(3);
        assertThat(usage.inputTokens()).isEqualTo(4100);
        assertThat(usage.outputTokens()).isEqualTo(350);
        assertThat(usage.cachedInputTokens()).isEqualTo(1536);
    }

    @Test
    @DisplayName("어느 호출도 캐시 정보를 주지 않으면 null 로 남겨 0 과 구분한다")
    void cachedIsNullWhenUnknown() {
        AiUsage usage = new AiUsage();
        usage.add(new ClassReportAiClient.AiChatResult(Map.of(), "{}", 2000, 180));
        assertThat(usage.cachedInputTokens()).isNull();
    }
}
