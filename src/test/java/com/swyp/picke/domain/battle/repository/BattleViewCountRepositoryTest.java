package com.swyp.picke.domain.battle.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.swyp.picke.domain.battle.entity.Battle;
import com.swyp.picke.domain.battle.enums.BattleCreatorType;
import com.swyp.picke.domain.battle.enums.BattleStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** 배틀 상세 조회처럼 요청마다 별도 트랜잭션에서 조회수를 올렸을 때를 검증한다 */
@DataJpaTest
@ActiveProfiles("test")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class BattleViewCountRepositoryTest {

    private static final int REQUESTS = 20;

    @Autowired private BattleRepository battleRepository;
    @Autowired private PlatformTransactionManager transactionManager;

    private final List<Long> createdIds = new ArrayList<>();

    @AfterEach
    void tearDown() {
        battleRepository.deleteAllById(createdIds);
    }

    @Test
    void 동시에_여러_번_조회해도_조회수가_요청_수만큼_오른다() throws Exception {
        Long battleId = saveBattle();
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(REQUESTS);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < REQUESTS; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    // getBattleDetail 과 같은 순서: 배틀을 읽고 → 조회수 +1 → 응답용 메모리 값 반영
                    tx.executeWithoutResult(status -> {
                        Battle battle = battleRepository.findById(battleId).orElseThrow();
                        battleRepository.increaseViewCount(battleId);
                        battle.reflectViewCountIncrease();
                    });
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get();
            }
        } finally {
            pool.shutdown();
        }

        assertThat(viewCountInDb(battleId)).isEqualTo(REQUESTS);
    }

    @Test
    void 엔티티의_다른_값을_저장해도_조회수를_예전_값으로_덮어쓰지_않는다() {
        Long battleId = saveBattle();
        TransactionTemplate tx = new TransactionTemplate(transactionManager);

        tx.executeWithoutResult(status -> {
            Battle battle = battleRepository.findById(battleId).orElseThrow(); // 조회수 0 으로 들고 있음
            battleRepository.increaseViewCount(battleId);
            battleRepository.increaseViewCount(battleId);
            battle.updateAudioDuration(120); // battle 전체 행 update 가 나간다
        });

        assertThat(viewCountInDb(battleId)).isEqualTo(2);
    }

    private Long saveBattle() {
        Long id = battleRepository.save(Battle.builder()
                .title("조회수 테스트")
                .summary("요약")
                .description("설명")
                .status(BattleStatus.PUBLISHED)
                .creatorType(BattleCreatorType.ADMIN)
                .build()).getId();
        createdIds.add(id);
        return id;
    }

    private int viewCountInDb(Long battleId) {
        return battleRepository.findById(battleId).orElseThrow().getViewCount();
    }
}
