package com.swyp.picke.domain.vote.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.swyp.picke.domain.battle.entity.Battle;
import com.swyp.picke.domain.battle.entity.BattleOption;
import com.swyp.picke.domain.battle.enums.BattleCreatorType;
import com.swyp.picke.domain.battle.enums.BattleStatus;
import com.swyp.picke.domain.user.entity.User;
import com.swyp.picke.domain.user.enums.UserRole;
import com.swyp.picke.domain.user.enums.UserStatus;
import com.swyp.picke.domain.vote.entity.BattleVote;
import com.swyp.picke.domain.vote.repository.BattleVoteRepository;
import jakarta.persistence.EntityManagerFactory;
import java.util.UUID;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.test.context.ActiveProfiles;

/** 리캡 승률·참여 배틀을 실제 쿼리로 검증한다 */
@DataJpaTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@ActiveProfiles("test")
class VoteQueryServiceRecapTest {

    @Autowired private BattleVoteRepository battleVoteRepository;
    @Autowired private TestEntityManager em;
    @Autowired private EntityManagerFactory emf;

    private VoteQueryService voteQueryService;
    private User me;

    @BeforeEach
    void setUp() {
        voteQueryService = new VoteQueryService(battleVoteRepository);
        me = user();
    }

    @Test
    void 승률은_내_선택지의_사후투표_수가_나머지보다_많은_배틀의_비율이다() {
        // 승: 내 선택지 3표 vs 1표
        Battle won = battle();
        BattleOption wonA = option(won, 1);
        BattleOption wonB = option(won, 2);
        vote(me, won, wonA, wonA);
        vote(user(), won, wonA, wonA);
        vote(user(), won, wonB, wonA);
        vote(user(), won, wonB, wonB);

        // 패: 의견을 바꿨는데 바꾼 쪽이 1표 vs 2표
        Battle lost = battle();
        BattleOption lostA = option(lost, 1);
        BattleOption lostB = option(lost, 2);
        vote(me, lost, lostA, lostB);
        vote(user(), lost, lostA, lostA);
        vote(user(), lost, lostB, lostA);

        // 동점은 승리가 아님: 1표 vs 1표
        Battle tied = battle();
        BattleOption tiedA = option(tied, 1);
        BattleOption tiedB = option(tied, 2);
        vote(me, tied, tiedA, tiedA);
        vote(user(), tied, tiedB, tiedB);

        // 사전투표만 한 배틀은 승률 계산에서 빠진다
        Battle preOnly = battle();
        BattleOption preOnlyA = option(preOnly, 1);
        option(preOnly, 2);
        vote(me, preOnly, preOnlyA, null);

        em.flush();
        em.clear();

        assertThat(voteQueryService.calculateBattleWinRate(me.getId())).isEqualTo(33); // 3개 중 1승
        assertThat(voteQueryService.findParticipatedBattleIds(me.getId()))
                .containsExactlyInAnyOrder(won.getId(), lost.getId(), tied.getId(), preOnly.getId());
    }

    @Test
    void 사후투표가_없으면_승률은_0이다() {
        Battle battle = battle();
        BattleOption a = option(battle, 1);
        option(battle, 2);
        vote(me, battle, a, null);
        em.flush();
        em.clear();

        assertThat(voteQueryService.calculateBattleWinRate(me.getId())).isZero();
    }

    @Test
    void 투표가_많아도_승률과_참여_배틀은_쿼리_3번으로_계산한다() {
        for (int i = 0; i < 10; i++) {
            Battle battle = battle();
            BattleOption a = option(battle, 1);
            BattleOption b = option(battle, 2);
            vote(me, battle, a, i % 2 == 0 ? a : b);
            vote(user(), battle, b, b);
        }
        em.flush();
        em.clear();

        Statistics stats = emf.unwrap(SessionFactory.class).getStatistics();
        stats.clear();

        voteQueryService.calculateBattleWinRate(me.getId());
        voteQueryService.findParticipatedBattleIds(me.getId());

        assertThat(stats.getPrepareStatementCount()).isEqualTo(3);
    }

    private User user() {
        return em.persist(User.builder()
                .userTag("u-" + UUID.randomUUID().toString().substring(0, 8))
                .nickname("유저").role(UserRole.USER).status(UserStatus.ACTIVE).build());
    }

    private Battle battle() {
        return em.persist(Battle.builder().title("배틀").summary("요약").description("설명")
                .status(BattleStatus.PUBLISHED).creatorType(BattleCreatorType.ADMIN).build());
    }

    private BattleOption option(Battle battle, int order) {
        return em.persist(BattleOption.builder().battle(battle).title("선택지 " + order)
                .stance("근거").representative("칸트").displayOrder(order).build());
    }

    private void vote(User user, Battle battle, BattleOption pre, BattleOption post) {
        BattleVote vote = BattleVote.createPreVote(user, battle, pre);
        if (post != null) {
            vote.doPostVote(post);
        }
        em.persist(vote);
    }
}
