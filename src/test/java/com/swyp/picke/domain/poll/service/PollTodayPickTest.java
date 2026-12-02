package com.swyp.picke.domain.poll.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.swyp.picke.domain.poll.entity.Poll;
import com.swyp.picke.domain.poll.enums.PollStatus;
import com.swyp.picke.domain.poll.repository.PollRepository;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class PollTodayPickTest {

    @Mock private PollRepository pollRepository;

    @InjectMocks private PollServiceImpl pollService;

    @Test
    void 오늘의_픽이_이미_있으면_한_번만_조회한다() {
        Poll picked = poll(LocalDate.now());
        when(pollRepository.findTodayPicks(eq(PollStatus.PUBLISHED), any(LocalDate.class), any(Pageable.class)))
                .thenReturn(List.of(picked));

        assertThat(pollService.getTodayPicks(1)).containsExactly(picked);

        verify(pollRepository, times(1)).findTodayPicks(any(), any(), any());
        verify(pollRepository, never()).findAutoAssignableTodayPicks(any(), any(), any());
    }

    @Test
    void 오늘의_픽이_없으면_후보를_오늘로_배정한_뒤_다시_조회한다() {
        Poll candidate = poll(null);
        when(pollRepository.findTodayPicks(eq(PollStatus.PUBLISHED), any(LocalDate.class), any(Pageable.class)))
                .thenReturn(List.of(), List.of(candidate));
        when(pollRepository.findAutoAssignableTodayPicks(eq(PollStatus.PUBLISHED), any(LocalDate.class), any(Pageable.class)))
                .thenReturn(List.of(candidate));

        assertThat(pollService.getTodayPicks(1)).containsExactly(candidate);

        assertThat(candidate.getTargetDate()).isEqualTo(LocalDate.now());
        verify(pollRepository, times(2)).findTodayPicks(any(), any(), any());
    }

    @Test
    void 배정할_후보도_없으면_다시_조회하지_않는다() {
        when(pollRepository.findTodayPicks(eq(PollStatus.PUBLISHED), any(LocalDate.class), any(Pageable.class)))
                .thenReturn(List.of());
        when(pollRepository.findAutoAssignableTodayPicks(eq(PollStatus.PUBLISHED), any(LocalDate.class), any(Pageable.class)))
                .thenReturn(List.of());

        assertThat(pollService.getTodayPicks(1)).isEmpty();

        verify(pollRepository, times(1)).findTodayPicks(any(), any(), any());
    }

    private Poll poll(LocalDate targetDate) {
        return Poll.builder().titlePrefix("앞").titleSuffix("뒤").targetDate(targetDate).status(PollStatus.PUBLISHED).build();
    }
}
