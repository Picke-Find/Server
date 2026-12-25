package com.swyp.picke.domain.home.service;

import com.swyp.picke.domain.home.dto.response.HomeResponse;
import com.swyp.picke.domain.notification.enums.NotificationCategory;
import com.swyp.picke.domain.notification.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 홈 화면 조회. 사용자와 상관없는 섹션은 캐시에서 읽고, 새 공지 여부만 사용자마다 계산한다 (#811).
 * 캐시가 맞으면 DB 트랜잭션을 열지 않도록 이 클래스에는 @Transactional 을 두지 않는다.
 */
@Service
@RequiredArgsConstructor
public class HomeService {

    private final HomeCache homeCache;
    private final HomeSectionLoader homeSectionLoader;
    private final NotificationService notificationService;

    public HomeResponse getHome(Long userId) {
        boolean newNotice = userId != null
                && notificationService.hasNewBroadcast(userId, NotificationCategory.NOTICE);
        return homeCache.getOrLoad(homeSectionLoader::load).toResponse(newNotice);
    }
}
