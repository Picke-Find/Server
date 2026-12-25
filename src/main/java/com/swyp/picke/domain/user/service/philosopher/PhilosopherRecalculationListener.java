package com.swyp.picke.domain.user.service.philosopher;

import com.swyp.picke.domain.user.enums.PhilosopherTypeTrigger;
import com.swyp.picke.domain.vote.event.GeneralPostVoteCompletedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 일반 배틀 사후투표가 커밋되면 같은 요청 안에서 바로 다시 계산한다 (PRD v1.1: 계산 중 상태 없음).
 * 투표는 이미 커밋됐으므로 계산이 실패해도 응답은 남고, 이전 결과가 유지된 채 다음 사후투표 때 다시 계산된다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PhilosopherRecalculationListener {

    private final PhilosopherFeature philosopherFeature;
    private final PhilosopherResultService philosopherResultService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onGeneralPostVote(GeneralPostVoteCompletedEvent event) {
        if (!philosopherFeature.isDynamicEnabled()) {
            return;
        }
        try {
            PhilosopherResultService.TypeChange change = philosopherResultService.recalculateInNewTransaction(event.userId(), PhilosopherTypeTrigger.POST_VOTE);
            if (change.changed()) {
                log.info("[Philosopher] 유형 변경 userId={} {} -> {}", change.userId(), change.before(), change.after());
            }
        } catch (RuntimeException e) {
            log.error("[Philosopher] 다시 계산 실패 userId={}", event.userId(), e);
        }
    }
}
