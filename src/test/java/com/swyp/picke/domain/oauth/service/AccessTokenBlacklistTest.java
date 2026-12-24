package com.swyp.picke.domain.oauth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.swyp.picke.domain.oauth.jwt.JwtProvider;
import com.swyp.picke.global.infra.redis.RedisMarkerStore;
import java.time.Duration;
import java.util.Base64;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

class AccessTokenBlacklistTest {

    private final RedisMarkerStore markerStore = mock(RedisMarkerStore.class);
    private JwtProvider jwtProvider;
    private AccessTokenBlacklist blacklist;

    @BeforeEach
    void setUp() {
        jwtProvider = new JwtProvider();
        ReflectionTestUtils.setField(jwtProvider, "secret",
                Base64.getEncoder().encodeToString("picke-test-jwt-secret-key-32bytes-long!!".getBytes()));
        ReflectionTestUtils.setField(jwtProvider, "accessTokenExpiration", 3_600_000L);
        jwtProvider.init();
        blacklist = new AccessTokenBlacklist(jwtProvider, markerStore);
    }

    @Test
    void 로그아웃하면_토큰_ID_를_남은_유효_시간만큼_저장한다() {
        String token = jwtProvider.createAccessToken(42L, "USER");
        given(markerStore.mark(anyString(), any())).willReturn(true);

        blacklist.revoke(token);

        ArgumentCaptor<Duration> ttl = ArgumentCaptor.forClass(Duration.class);
        verify(markerStore).mark(eq("auth:blacklist:" + jwtProvider.getTokenId(token)), ttl.capture());
        assertThat(ttl.getValue()).isBetween(Duration.ofMinutes(59), Duration.ofMinutes(60));
    }

    @Test
    void 발급할_때마다_토큰_ID_가_다르다() {
        assertThat(jwtProvider.getTokenId(jwtProvider.createAccessToken(42L, "USER")))
                .isNotEqualTo(jwtProvider.getTokenId(jwtProvider.createAccessToken(42L, "USER")));
    }

    @Test
    void 블랙리스트에_있으면_막힌_토큰이다() {
        String token = jwtProvider.createAccessToken(42L, "USER");
        given(markerStore.isMarked("auth:blacklist:" + jwtProvider.getTokenId(token))).willReturn(true);

        assertThat(blacklist.isRevoked(token)).isTrue();
    }

    @Test
    void 토큰_ID_가_없는_옛_토큰은_토큰_해시로_가리킨다() {
        JwtProvider spy = org.mockito.Mockito.spy(jwtProvider);
        String token = jwtProvider.createAccessToken(42L, "USER");
        org.mockito.Mockito.doReturn(null).when(spy).getTokenId(token);
        AccessTokenBlacklist legacy = new AccessTokenBlacklist(spy, markerStore);
        given(markerStore.mark(anyString(), any())).willReturn(true);

        legacy.revoke(token);
        legacy.isRevoked(token);

        verify(markerStore).mark(startsWith("auth:blacklist:sha256:"), any());
        verify(markerStore).isMarked(startsWith("auth:blacklist:sha256:"));
    }

    @Test
    void 검증에_실패한_토큰이나_빈_토큰은_넣지_않는다() {
        blacklist.revoke("not-a-jwt");
        blacklist.revoke(null);

        verify(markerStore, never()).mark(anyString(), any());
    }
}
