package com.swyp.picke.domain.battle.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.swyp.picke.domain.battle.entity.Battle;
import com.swyp.picke.domain.battle.enums.BattleCreatorType;
import com.swyp.picke.domain.battle.enums.BattleStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.test.context.ActiveProfiles;

@DataJpaTest
@ActiveProfiles("test")
class BattleParticipantCountRepositoryTest {

    @Autowired private BattleRepository battleRepository;
    @Autowired private TestEntityManager em;

    @Test
    void 영속성_컨텍스트가_비워진_뒤에도_참여자_수가_오른다() {
        Long battleId = saveBattle();
        battleRepository.findById(battleId).orElseThrow();

        // 크레딧 쿼리(clearAutomatically = true)가 하는 일과 같다
        em.clear();
        battleRepository.increaseParticipantCount(battleId);

        assertThat(participantsInDb(battleId)).isEqualTo(1L);
    }

    @Test
    void 엔티티의_다른_값을_저장해도_참여자_수를_예전_값으로_덮어쓰지_않는다() {
        Long battleId = saveBattle();
        Battle battle = battleRepository.findById(battleId).orElseThrow(); // 참여자 0 으로 들고 있음

        battleRepository.increaseParticipantCount(battleId);
        battleRepository.increaseParticipantCount(battleId);
        battle.updateAudioDuration(120); // battle 전체 행 update 가 나간다
        em.flush();

        assertThat(participantsInDb(battleId)).isEqualTo(2L);
    }

    private Long saveBattle() {
        Long id = battleRepository.saveAndFlush(Battle.builder()
                .title("참여자 수 테스트")
                .summary("요약")
                .description("설명")
                .status(BattleStatus.PUBLISHED)
                .creatorType(BattleCreatorType.ADMIN)
                .build()).getId();
        em.clear();
        return id;
    }

    private Long participantsInDb(Long battleId) {
        em.flush();
        em.clear();
        return battleRepository.findById(battleId).orElseThrow().getTotalParticipantsCount();
    }
}
