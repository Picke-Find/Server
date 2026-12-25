package com.swyp.picke.global.infra.redis;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;

class RedisStartupCheckTest {

    private final RedisConnectionFactory connectionFactory = mock(RedisConnectionFactory.class);
    private final RedisStartupCheck startupCheck = new RedisStartupCheck(connectionFactory);

    @Test
    void 연결되면_PING_후_연결을_닫는다() {
        RedisConnection connection = mock(RedisConnection.class);
        given(connectionFactory.getConnection()).willReturn(connection);
        given(connection.ping()).willReturn("PONG");

        startupCheck.ping();

        verify(connection).ping();
        verify(connection).close();
    }

    @Test
    void 연결에_실패해도_예외를_던지지_않는다() {
        given(connectionFactory.getConnection())
                .willThrow(new RedisConnectionFailureException("Unable to connect to Redis"));

        assertThatCode(startupCheck::ping).doesNotThrowAnyException();
    }
}
