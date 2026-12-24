package com.swyp.picke.domain.home.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;

import com.swyp.picke.domain.home.dto.response.HomeResponse;
import com.swyp.picke.domain.notification.enums.NotificationCategory;
import com.swyp.picke.domain.notification.service.NotificationService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class HomeServiceTest {

    private static final HomeSections SECTIONS = new HomeSections(
            List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of());

    @Mock
    private HomeCache homeCache;

    @Mock
    private HomeSectionLoader homeSectionLoader;

    @Mock
    private NotificationService notificationService;

    @InjectMocks
    private HomeService homeService;

    @Test
    void 캐시된_섹션에_사용자별_새_공지_여부를_붙인다() {
        given(homeCache.getOrLoad(any())).willReturn(SECTIONS);
        given(notificationService.hasNewBroadcast(1L, NotificationCategory.NOTICE)).willReturn(true);

        HomeResponse response = homeService.getHome(1L);

        assertThat(response.newNotice()).isTrue();
        assertThat(response.editorPicks()).isSameAs(SECTIONS.editorPicks());
    }

    @Test
    void 비로그인이면_새_공지를_조회하지_않는다() {
        given(homeCache.getOrLoad(any())).willReturn(SECTIONS);

        HomeResponse response = homeService.getHome(null);

        assertThat(response.newNotice()).isFalse();
        verifyNoInteractions(notificationService);
    }
}
