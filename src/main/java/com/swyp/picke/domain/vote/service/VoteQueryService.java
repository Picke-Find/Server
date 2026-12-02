package com.swyp.picke.domain.vote.service;

import com.swyp.picke.domain.battle.entity.BattleOption;
import com.swyp.picke.domain.user.enums.VoteSide;
import com.swyp.picke.domain.vote.entity.BattleVote;
import com.swyp.picke.domain.vote.repository.BattleVoteRepository;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class VoteQueryService {

    private final BattleVoteRepository battleVoteRepository;

    public List<BattleVote> findUserVotes(Long userId, int offset, int size, VoteSide voteSide) {
        PageRequest pageable = PageRequest.of(offset / size, size);
        if (voteSide == VoteSide.PRO) {
            return battleVoteRepository.findByUserIdAndPreVoteOptionDisplayOrderAndPostVoteOptionIsNotNullOrderByCreatedAtDesc(userId, 1, pageable);
        }
        if (voteSide == VoteSide.CON) {
            return battleVoteRepository.findByUserIdAndPreVoteOptionDisplayOrderNotAndPostVoteOptionIsNotNullOrderByCreatedAtDesc(userId, 1, pageable);
        }
        return battleVoteRepository.findByUserIdAndPostVoteOptionIsNotNullOrderByCreatedAtDesc(userId, pageable);
    }

    public long countUserVotes(Long userId, VoteSide voteSide) {
        if (voteSide == VoteSide.PRO) {
            return battleVoteRepository.countByUserIdAndPreVoteOptionDisplayOrderAndPostVoteOptionIsNotNull(userId, 1);
        }
        if (voteSide == VoteSide.CON) {
            return battleVoteRepository.countByUserIdAndPreVoteOptionDisplayOrderNotAndPostVoteOptionIsNotNull(userId, 1);
        }
        return battleVoteRepository.countByUserIdAndPostVoteOptionIsNotNull(userId);
    }

    public Map<Long, BattleOption> findPostVoteOptionsByBattleIds(Long userId, List<Long> battleIds) {
        if (battleIds.isEmpty()) {
            return Map.of();
        }

        return battleVoteRepository.findByUserIdAndBattleIdInWithPostVoteOption(userId, battleIds).stream()
                .filter(vote -> vote.getPostVoteOption() != null)
                .collect(Collectors.toMap(
                        vote -> vote.getBattle().getId(),
                        BattleVote::getPostVoteOption,
                        (first, second) -> second
                ));
    }

    public long countTotalParticipation(Long userId) {
        return battleVoteRepository.countByUserIdAndClassroomIsNull(userId);
    }

    public long countOpinionChanges(Long userId) {
        return battleVoteRepository.countOpinionChangesByUserId(userId);
    }

    /**
     * 배틀 승률(%): 내가 사후투표한 일반 배틀 중, 내 선택지의 사후투표 수가 나머지 선택지 합보다 많은 배틀의 비율.
     * 동점은 승리로 보지 않는다. 투표 수는 votes 테이블에서 집계한다 (battle_options.vote_count 는 배틀 투표에 쓰이지 않음).
     */
    public int calculateBattleWinRate(Long userId) {
        Map<Long, Long> myOptionByBattleId = new HashMap<>();
        for (Object[] row : battleVoteRepository.findPostVoteOptionIdsByUserId(userId)) {
            myOptionByBattleId.put((Long) row[0], (Long) row[1]);
        }
        if (myOptionByBattleId.isEmpty()) {
            return 0;
        }

        Map<Long, Long> totalByBattleId = new HashMap<>();
        Map<Long, Long> mineByBattleId = new HashMap<>();
        for (Object[] row : battleVoteRepository.countPostVotesByBattleIdsGroupByOption(myOptionByBattleId.keySet())) {
            Long battleId = (Long) row[0];
            Long optionId = (Long) row[1];
            long count = ((Number) row[2]).longValue();
            totalByBattleId.merge(battleId, count, Long::sum);
            if (optionId.equals(myOptionByBattleId.get(battleId))) {
                mineByBattleId.put(battleId, count);
            }
        }

        long wins = myOptionByBattleId.keySet().stream()
                .filter(battleId -> {
                    long mine = mineByBattleId.getOrDefault(battleId, 0L);
                    long others = totalByBattleId.getOrDefault(battleId, 0L) - mine;
                    return mine > others;
                })
                .count();

        return (int) (wins * 100 / myOptionByBattleId.size());
    }

    public List<Long> findParticipatedBattleIds(Long userId) {
        return battleVoteRepository.findParticipatedBattleIdsByUserId(userId).stream()
                .distinct()
                .toList();
    }

    public List<Long> findFirstNBattleIds(Long userId, int n) {
        return battleVoteRepository.findByUserIdOrderByCreatedAtAsc(userId, PageRequest.of(0, n)).stream()
                .map(v -> v.getBattle().getId())
                .distinct()
                .toList();
    }

    public List<Long> findFirstNVotedOptionIds(Long userId, int n) {
        return battleVoteRepository.findByUserIdOrderByCreatedAtAsc(userId, PageRequest.of(0, n)).stream()
                .map(v -> {
                    if (v.getPostVoteOption() != null) {
                        return v.getPostVoteOption().getId();
                    }
                    if (v.getPreVoteOption() != null) {
                        return v.getPreVoteOption().getId();
                    }
                    return null;
                })
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }
}
