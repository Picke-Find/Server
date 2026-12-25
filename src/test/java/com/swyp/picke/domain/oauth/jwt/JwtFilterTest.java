package com.swyp.picke.domain.oauth.jwt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.swyp.picke.domain.oauth.service.AccessTokenBlacklist;
import com.swyp.picke.domain.user.enums.UserStatus;
import com.swyp.picke.domain.user.service.UserAccessService;
import jakarta.servlet.FilterChain;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

@ExtendWith(MockitoExtension.class)
class JwtFilterTest {

    @Mock
    private JwtProvider jwtProvider;

    @Mock
    private UserAccessService userAccessService;

    @Mock
    private AccessTokenBlacklist accessTokenBlacklist;

    @Mock
    private FilterChain filterChain;

    private JwtFilter jwtFilter;

    @BeforeEach
    void setUp() {
        jwtFilter = new JwtFilter(jwtProvider, userAccessService, accessTokenBlacklist);
    }

    @Test
    void doFilterInternal_유효한_토큰이면_오늘자_활동을_기록한다() throws Exception {
        stubValidToken();
        stubStatus(UserStatus.ACTIVE);

        MockHttpServletRequest request = authorizedRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtFilter.doFilterInternal(request, response, filterChain);

        verify(userAccessService).recordDailyActivity(42L);
        verify(filterChain).doFilter(request, response);
    }

    @Test
    void doFilterInternal_활동_기록이_실패해도_요청_처리는_계속된다() throws Exception {
        stubValidToken();
        stubStatus(UserStatus.ACTIVE);
        doThrow(new RuntimeException("DB down")).when(userAccessService).recordDailyActivity(any());

        MockHttpServletRequest request = authorizedRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtFilter.doFilterInternal(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
    }

    @Test
    void doFilterInternal_로그아웃한_토큰은_401로_거절한다() throws Exception {
        when(jwtProvider.validateToken("valid-token")).thenReturn(true);
        when(accessTokenBlacklist.isRevoked("valid-token")).thenReturn(true);

        MockHttpServletRequest request = authorizedRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtFilter.doFilterInternal(request, response, filterChain);

        verify(filterChain, never()).doFilter(request, response);
        assertThat(response.getStatus()).isEqualTo(401);
        verify(userAccessService, never()).getStatus(any());
        verify(userAccessService, never()).recordDailyActivity(any());
    }

    @ParameterizedTest
    @EnumSource(value = UserStatus.class, names = {"ACTIVE", "PENDING"})
    void doFilterInternal_정상_계정은_요청을_통과시킨다(UserStatus status) throws Exception {
        stubValidToken();
        stubStatus(status);

        MockHttpServletRequest request = authorizedRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtFilter.doFilterInternal(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @ParameterizedTest
    @CsvSource({"SUSPENDED,403", "BANNED,403", "DELETED,401"})
    void doFilterInternal_막힌_계정은_요청을_거절한다(UserStatus status, int httpStatus) throws Exception {
        when(jwtProvider.validateToken("valid-token")).thenReturn(true);
        when(jwtProvider.getUserId("valid-token")).thenReturn(42L);
        stubStatus(status);

        MockHttpServletRequest request = authorizedRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtFilter.doFilterInternal(request, response, filterChain);

        verify(filterChain, never()).doFilter(request, response);
        assertThat(response.getStatus()).isEqualTo(httpStatus);
    }

    @Test
    void doFilterInternal_없는_계정은_401로_거절한다() throws Exception {
        when(jwtProvider.validateToken("valid-token")).thenReturn(true);
        when(jwtProvider.getUserId("valid-token")).thenReturn(42L);
        when(userAccessService.getStatus(42L)).thenReturn(Optional.empty());

        MockHttpServletRequest request = authorizedRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtFilter.doFilterInternal(request, response, filterChain);

        verify(filterChain, never()).doFilter(request, response);
        assertThat(response.getStatus()).isEqualTo(401);
    }

    @Test
    void 홈은_토큰이_있으면_사용자를_식별한다() throws Exception {
        stubValidToken();
        stubStatus(UserStatus.ACTIVE);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/home");
        request.setRequestURI("/api/v1/home");
        request.addHeader("Authorization", "Bearer valid-token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<Object> principal = new AtomicReference<>();
        doAnswer(invocation -> {
            principal.set(SecurityContextHolder.getContext().getAuthentication().getPrincipal());
            return null;
        }).when(filterChain).doFilter(request, response);

        try {
            assertThat(jwtFilter.shouldNotFilter(request)).isFalse();
            jwtFilter.doFilterInternal(request, response, filterChain);
        } finally {
            SecurityContextHolder.clearContext();
        }

        assertThat(principal.get()).isEqualTo(42L);
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void 홈은_토큰이_없어도_통과한다() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/home");
        request.setRequestURI("/api/v1/home");
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(jwtFilter.shouldNotFilter(request)).isFalse();
        jwtFilter.doFilterInternal(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        assertThat(response.getStatus()).isEqualTo(200);
        verify(userAccessService, never()).getStatus(any());
    }

    private void stubValidToken() {
        when(jwtProvider.validateToken("valid-token")).thenReturn(true);
        when(jwtProvider.getUserId("valid-token")).thenReturn(42L);
        when(jwtProvider.getRole("valid-token")).thenReturn("USER");
    }

    private void stubStatus(UserStatus status) {
        when(userAccessService.getStatus(42L)).thenReturn(Optional.of(status));
    }

    private static MockHttpServletRequest authorizedRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/me/mypage");
        request.addHeader("Authorization", "Bearer valid-token");
        return request;
    }
}
