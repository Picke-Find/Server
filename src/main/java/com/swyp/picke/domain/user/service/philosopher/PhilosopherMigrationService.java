package com.swyp.picke.domain.user.service.philosopher;

import com.swyp.picke.domain.user.enums.PhilosopherType;
import com.swyp.picke.domain.user.enums.PhilosopherTypeTrigger;
import com.swyp.picke.domain.user.repository.UserProfileRepository;
import com.swyp.picke.domain.user.service.philosopher.PhilosopherResultService.TypeChange;
import com.swyp.picke.global.common.exception.CustomException;
import com.swyp.picke.global.common.exception.ErrorCode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 기존 사용자 일괄 전환 (PRD v1.1 9장).
 * 탈퇴하지 않은 회원 전체를 사후투표 전체로 다시 계산한다. 기존 유형이 있으면 같은 0.10 문턱을 쓰고,
 * 과거 응답을 순서대로 재생하지 않으므로 사용자당 변경·알림은 최대 1번이다. 같은 입력이면 다시 실행해도 결과가 같다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PhilosopherMigrationService {

    public static final String KEEP = "유지";
    public static final String KEEP_UNDER_MARGIN = "유지 (문턱 미달)";
    public static final String CHANGE = "변경";
    public static final String FIRST = "최초 공개";
    public static final String LOCKED = "5개 미만 잠금";
    public static final String HIDDEN = "계속 미공개";

    private final UserProfileRepository userProfileRepository;
    private final PhilosopherResultService philosopherResultService;
    private final PhilosopherFeature philosopherFeature;

    public record Change(Long userId, PhilosopherType before, PhilosopherType after, int validCount) {
    }

    public record Report(
            boolean applied,
            int targetUsers,
            Map<String, Integer> categories,
            /** 유형이 A → B 로 바뀌는 사용자 (알림 대상) */
            List<Change> changes,
            /** 기존 유형이 있었지만 유효 5개 미만이라 잠금으로 바뀌는 사용자 */
            List<Change> locked,
            int notified,
            List<Long> failedUserIds,
            String algorithmVersion,
            String calibrationVersion
    ) {
    }

    /** 쓰기 없이 결과만 본다 */
    public Report preview() {
        return run(false);
    }

    /**
     * 적용한다. 유동화 플래그를 먼저 켜야 한다. 꺼진 채로 적용하면 유형이 빈 5개 미만 사용자를
     * 기존 방식(처음 5개 투표)이 다시 채워 버린다.
     */
    public Report apply() {
        if (!philosopherFeature.isDynamicEnabled()) {
            throw new CustomException(ErrorCode.PHILOSOPHER_DYNAMIC_DISABLED);
        }
        return run(true);
    }

    private Report run(boolean apply) {
        List<Long> userIds = userProfileRepository.findActiveUserIds();
        Map<String, Integer> categories = new LinkedHashMap<>();
        for (String category : List.of(KEEP, KEEP_UNDER_MARGIN, CHANGE, FIRST, LOCKED, HIDDEN)) {
            categories.put(category, 0);
        }
        List<Change> changes = new ArrayList<>();
        List<Change> locked = new ArrayList<>();
        List<Long> failed = new ArrayList<>();
        int notified = 0;

        for (Long userId : userIds) {
            TypeChange change;
            try {
                change = apply
                        ? philosopherResultService.recalculateInNewTransaction(userId, PhilosopherTypeTrigger.MIGRATION)
                        : philosopherResultService.preview(userId);
            } catch (RuntimeException e) {
                log.error("[Philosopher] 일괄 전환 실패 userId={}", userId, e);
                failed.add(userId);
                continue;
            }
            String category = categoryOf(change);
            categories.merge(category, 1, Integer::sum);
            Change row = new Change(userId, change.before(), change.after(), change.validCount());
            if (CHANGE.equals(category)) {
                changes.add(row);
            } else if (LOCKED.equals(category)) {
                locked.add(row);
            }
            if (change.notified()) {
                notified++;
            }
        }
        log.info("[Philosopher] 일괄 전환 {} 대상={} {} 실패={}", apply ? "적용" : "미리보기", userIds.size(), categories, failed.size());
        return new Report(apply, userIds.size(), categories, changes, locked, notified, failed,
                PhilosopherCalibration.ALGORITHM_VERSION, PhilosopherCalibration.CALIBRATION_VERSION);
    }

    static String categoryOf(TypeChange change) {
        if (change.after() == null) {
            return change.before() == null ? HIDDEN : LOCKED;
        }
        if (change.before() == null) {
            return FIRST;
        }
        if (change.before() == change.after()) {
            return change.top() != change.after() ? KEEP_UNDER_MARGIN : KEEP;
        }
        return CHANGE;
    }
}
