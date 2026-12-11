package com.swyp.picke.domain.admin.controller;

import com.swyp.picke.domain.user.service.philosopher.PhilosopherMigrationService;
import com.swyp.picke.domain.user.service.philosopher.PhilosopherResultService;
import com.swyp.picke.global.common.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "관리자 철학자 유형 API", description = "철학자 유형 유동화(PRD v1.1) 기존 사용자 일괄 전환·변경 알림")
@RestController
@RequestMapping("/api/v1/admin/philosophers")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminPhilosopherController {

    private final PhilosopherMigrationService philosopherMigrationService;
    private final PhilosopherResultService philosopherResultService;

    @Operation(summary = "일괄 전환 미리보기", description = "쓰기 없이 유지·변경·최초 공개·잠금 인원과 변경 명단을 계산한다.")
    @GetMapping("/migration")
    public ApiResponse<PhilosopherMigrationService.Report> preview() {
        return ApiResponse.onSuccess(philosopherMigrationService.preview());
    }

    @Operation(summary = "일괄 전환 적용",
            description = "탈퇴하지 않은 회원 전체를 다시 계산해 저장한다. PHILOSOPHER_DYNAMIC_ENABLED 를 먼저 켜야 한다. "
                    + "알림 플래그가 켜져 있으면 유형이 바뀐 사용자에게 앱 내 알림 1건을 만든다.")
    @PostMapping("/migration")
    public ApiResponse<PhilosopherMigrationService.Report> apply() {
        return ApiResponse.onSuccess(philosopherMigrationService.apply());
    }

    @Operation(summary = "보류된 일괄 전환 알림 보내기",
            description = "알림 플래그를 끈 채 일괄 전환했을 때, 앱 대응 뒤 플래그를 켜고 부른다. 이력당 1건이라 다시 불러도 중복되지 않는다.")
    @PostMapping("/migration/notifications")
    public ApiResponse<Integer> sendPendingNotifications() {
        return ApiResponse.onSuccess(philosopherResultService.sendPendingMigrationNotifications());
    }
}
