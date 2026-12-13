package com.swyp.picke.domain.user.service.philosopher;

import static com.swyp.picke.domain.user.enums.PhilosopherType.KANT;
import static com.swyp.picke.domain.user.enums.PhilosopherType.MARX;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.swyp.picke.domain.user.enums.PhilosopherTypeTrigger;
import com.swyp.picke.domain.user.repository.UserProfileRepository;
import com.swyp.picke.domain.user.service.philosopher.PhilosopherResultService.TypeChange;
import com.swyp.picke.global.common.exception.CustomException;
import com.swyp.picke.global.common.exception.ErrorCode;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PhilosopherMigrationServiceTest {

    @Mock private UserProfileRepository userProfileRepository;
    @Mock private PhilosopherResultService philosopherResultService;
    @Mock private PhilosopherFeature philosopherFeature;

    @InjectMocks
    private PhilosopherMigrationService service;

    @Test
    @DisplayName("미리보기는 저장하지 않고 유지·문턱 미달·변경·최초·잠금·미공개로 나눈다")
    void previewCategorizes() {
        when(userProfileRepository.findActiveUserIds()).thenReturn(List.of(1L, 2L, 3L, 4L, 5L, 6L, 7L));
        when(philosopherResultService.preview(1L)).thenReturn(change(1L, KANT, KANT, KANT));
        when(philosopherResultService.preview(2L)).thenReturn(change(2L, KANT, KANT, MARX));
        when(philosopherResultService.preview(3L)).thenReturn(change(3L, KANT, MARX, MARX));
        when(philosopherResultService.preview(4L)).thenReturn(change(4L, null, MARX, MARX));
        when(philosopherResultService.preview(5L)).thenReturn(change(5L, KANT, null, null));
        when(philosopherResultService.preview(6L)).thenReturn(change(6L, null, null, null));
        when(philosopherResultService.preview(7L)).thenThrow(new IllegalStateException("boom"));

        PhilosopherMigrationService.Report report = service.preview();

        assertThat(report.applied()).isFalse();
        assertThat(report.categories()).containsEntry(PhilosopherMigrationService.KEEP, 1)
                .containsEntry(PhilosopherMigrationService.KEEP_UNDER_MARGIN, 1)
                .containsEntry(PhilosopherMigrationService.CHANGE, 1)
                .containsEntry(PhilosopherMigrationService.FIRST, 1)
                .containsEntry(PhilosopherMigrationService.LOCKED, 1)
                .containsEntry(PhilosopherMigrationService.HIDDEN, 1);
        assertThat(report.changes()).extracting(PhilosopherMigrationService.Change::userId).containsExactly(3L);
        assertThat(report.locked()).extracting(PhilosopherMigrationService.Change::userId).containsExactly(5L);
        assertThat(report.failedUserIds()).containsExactly(7L);
        verify(philosopherResultService, never()).recalculateInNewTransaction(anyLong(), any());
    }

    @Test
    @DisplayName("적용은 유동화 플래그가 켜져 있어야 한다")
    void applyRequiresDynamicFlag() {
        when(philosopherFeature.isDynamicEnabled()).thenReturn(false);

        assertThatThrownBy(() -> service.apply())
                .isInstanceOf(CustomException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.PHILOSOPHER_DYNAMIC_DISABLED);
        verify(userProfileRepository, never()).findActiveUserIds();
    }

    @Test
    @DisplayName("적용은 사용자마다 일괄 전환 원인으로 다시 계산하고 알림 수를 센다")
    void applyRecalculatesWithMigrationTrigger() {
        when(philosopherFeature.isDynamicEnabled()).thenReturn(true);
        when(userProfileRepository.findActiveUserIds()).thenReturn(List.of(1L));
        when(philosopherResultService.recalculateInNewTransaction(1L, PhilosopherTypeTrigger.MIGRATION))
                .thenReturn(new TypeChange(1L, KANT, MARX, MARX, 9, true));

        PhilosopherMigrationService.Report report = service.apply();

        assertThat(report.applied()).isTrue();
        assertThat(report.notified()).isEqualTo(1);
        assertThat(report.changes()).hasSize(1);
    }

    private static TypeChange change(Long userId, com.swyp.picke.domain.user.enums.PhilosopherType before,
                                     com.swyp.picke.domain.user.enums.PhilosopherType after,
                                     com.swyp.picke.domain.user.enums.PhilosopherType top) {
        return new TypeChange(userId, before, after, top, after == null ? 3 : 6, false);
    }
}
