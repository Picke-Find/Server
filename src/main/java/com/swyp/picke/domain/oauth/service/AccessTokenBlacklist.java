package com.swyp.picke.domain.oauth.service;

import com.swyp.picke.domain.oauth.jwt.JwtProvider;
import com.swyp.picke.global.infra.redis.RedisMarkerStore;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Date;
import java.util.HexFormat;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 로그아웃·탈퇴한 access token 블랙리스트 (#813). 토큰의 남은 유효 시간만큼만 Redis 에 남긴다.
 * 토큰 ID(jti)로 가리키고, jti 가 없는 옛 토큰은 토큰 문자열의 SHA-256 으로 가리킨다.
 * Redis 장애 시에는 블랙리스트를 확인하지 못해 통과시킨다(로그만 남김).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AccessTokenBlacklist {

    static final String KEY_PREFIX = "auth:blacklist:";

    private final JwtProvider jwtProvider;
    private final RedisMarkerStore markerStore;

    /** 유효한 토큰만 넣는다. 이미 만료됐거나 서명이 틀린 토큰은 어차피 필터에서 막히므로 넘어간다. */
    public void revoke(String accessToken) {
        if (accessToken == null || !jwtProvider.validateToken(accessToken)) {
            return;
        }
        Date expiration = jwtProvider.getExpiration(accessToken);
        Duration remaining = Duration.ofMillis(expiration.getTime() - System.currentTimeMillis());
        if (remaining.isNegative() || remaining.isZero()) {
            return;
        }
        if (!markerStore.mark(key(accessToken), remaining)) {
            log.warn("[AccessTokenBlacklist] 로그아웃 토큰을 블랙리스트에 넣지 못했습니다. 만료까지 최대 {}분 쓸 수 있습니다.",
                    remaining.toMinutes());
        }
    }

    /** 검증을 통과한 토큰에만 부른다. */
    public boolean isRevoked(String accessToken) {
        return markerStore.isMarked(key(accessToken));
    }

    private String key(String accessToken) {
        String tokenId = jwtProvider.getTokenId(accessToken);
        return KEY_PREFIX + (tokenId != null ? tokenId : "sha256:" + sha256(accessToken));
    }

    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
