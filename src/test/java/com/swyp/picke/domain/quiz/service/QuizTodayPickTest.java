package com.swyp.picke.domain.quiz.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.swyp.picke.domain.quiz.entity.Quiz;
import com.swyp.picke.domain.quiz.enums.QuizStatus;
import com.swyp.picke.domain.quiz.repository.QuizRepository;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class QuizTodayPickTest {

    @Mock private QuizRepository quizRepository;

    @InjectMocks private QuizServiceImpl quizService;

    @Test
    void 오늘의_픽이_이미_있으면_한_번만_조회한다() {
        Quiz picked = quiz(LocalDate.now());
        when(quizRepository.findTodayPicks(eq(QuizStatus.PUBLISHED), any(LocalDate.class), any(Pageable.class)))
                .thenReturn(List.of(picked));

        assertThat(quizService.getTodayPicks(1)).containsExactly(picked);

        verify(quizRepository, times(1)).findTodayPicks(any(), any(), any());
        verify(quizRepository, never()).findAutoAssignableTodayPicks(any(), any(), any());
    }

    @Test
    void 오늘의_픽이_없으면_후보를_오늘로_배정한_뒤_다시_조회한다() {
        Quiz candidate = quiz(null);
        when(quizRepository.findTodayPicks(eq(QuizStatus.PUBLISHED), any(LocalDate.class), any(Pageable.class)))
                .thenReturn(List.of(), List.of(candidate));
        when(quizRepository.findAutoAssignableTodayPicks(eq(QuizStatus.PUBLISHED), any(LocalDate.class), any(Pageable.class)))
                .thenReturn(List.of(candidate));

        assertThat(quizService.getTodayPicks(1)).containsExactly(candidate);

        assertThat(candidate.getTargetDate()).isEqualTo(LocalDate.now());
        verify(quizRepository, times(2)).findTodayPicks(any(), any(), any());
    }

    @Test
    void 배정할_후보도_없으면_다시_조회하지_않는다() {
        when(quizRepository.findTodayPicks(eq(QuizStatus.PUBLISHED), any(LocalDate.class), any(Pageable.class)))
                .thenReturn(List.of());
        when(quizRepository.findAutoAssignableTodayPicks(eq(QuizStatus.PUBLISHED), any(LocalDate.class), any(Pageable.class)))
                .thenReturn(List.of());

        assertThat(quizService.getTodayPicks(1)).isEmpty();

        verify(quizRepository, times(1)).findTodayPicks(any(), any(), any());
    }

    private Quiz quiz(LocalDate targetDate) {
        return Quiz.builder().title("퀴즈").targetDate(targetDate).status(QuizStatus.PUBLISHED).build();
    }
}
