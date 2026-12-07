package com.swyp.picke.global.common.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.swyp.picke.global.common.exception.CustomException;
import com.swyp.picke.global.common.exception.ErrorCode;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.Signature;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class ApiLoggingAspectTest {

    private final ApiLoggingAspect aspect = new ApiLoggingAspect();
    private ProceedingJoinPoint joinPoint;

    @BeforeEach
    void setUp() {
        joinPoint = mock(ProceedingJoinPoint.class);
        Signature signature = mock(Signature.class);
        when(joinPoint.getSignature()).thenReturn(signature);
        when(signature.getDeclaringType()).thenReturn(ApiLoggingAspectTest.class);
        when(signature.getName()).thenReturn("refresh");
    }

    @Test
    @DisplayName("CustomException 메시지는 에러 코드와 메시지로 채워진다")
    void customExceptionHasMessage() {
        CustomException e = new CustomException(ErrorCode.INTERNAL_SERVER_ERROR);

        assertThat(e.getMessage()).isEqualTo("COMMON_500 " + ErrorCode.INTERNAL_SERVER_ERROR.getMessage());
    }

    @Test
    @DisplayName("4xx 비즈니스 실패는 WARN 으로 에러 코드와 상태를 남긴다")
    void clientErrorLoggedAsWarnWithCode(CapturedOutput output) throws Throwable {
        ErrorCode code = firstWithStatusClass(4);
        when(joinPoint.proceed()).thenThrow(new CustomException(code));

        assertThatThrownBy(() -> aspect.logApiExecution(joinPoint)).isInstanceOf(CustomException.class);

        assertThat(output).contains("WARN").contains("[API FAIL]")
                .contains("Code: " + code.getCode())
                .contains("Status: " + code.getHttpStatus().value())
                .doesNotContain("[API ERROR]");
    }

    @Test
    @DisplayName("5xx 비즈니스 예외는 ERROR 로 남긴다")
    void serverErrorLoggedAsError(CapturedOutput output) throws Throwable {
        when(joinPoint.proceed()).thenThrow(new CustomException(ErrorCode.INTERNAL_SERVER_ERROR));

        assertThatThrownBy(() -> aspect.logApiExecution(joinPoint)).isInstanceOf(CustomException.class);

        assertThat(output).contains("ERROR").contains("[API ERROR]").contains("Code: COMMON_500");
    }

    @Test
    @DisplayName("예상하지 못한 예외는 ERROR 로 예외 종류와 메시지를 남긴다")
    void unexpectedExceptionLoggedWithType(CapturedOutput output) throws Throwable {
        when(joinPoint.proceed()).thenThrow(new IllegalStateException("boom"));

        assertThatThrownBy(() -> aspect.logApiExecution(joinPoint)).isInstanceOf(IllegalStateException.class);

        assertThat(output).contains("[API ERROR]").contains("Exception: IllegalStateException").contains("Message: boom");
    }

    private static ErrorCode firstWithStatusClass(int series) {
        for (ErrorCode code : ErrorCode.values()) {
            if (code.getHttpStatus().value() / 100 == series) {
                return code;
            }
        }
        throw new IllegalStateException("no error code for " + series + "xx");
    }
}
