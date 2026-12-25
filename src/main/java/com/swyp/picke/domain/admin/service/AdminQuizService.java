package com.swyp.picke.domain.admin.service;

import com.swyp.picke.domain.admin.dto.quiz.request.AdminQuizCreateRequest;
import com.swyp.picke.domain.admin.dto.quiz.request.AdminQuizUpdateRequest;
import com.swyp.picke.domain.admin.dto.quiz.response.AdminQuizDeleteResponse;
import com.swyp.picke.domain.admin.dto.quiz.response.AdminQuizDetailResponse;
import com.swyp.picke.domain.home.service.HomeCache;
import com.swyp.picke.domain.quiz.service.QuizService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 홈에 보이는 내용을 바꾸는 작업은 끝난 뒤 홈 캐시를 지운다 (#811). */
@Service
@RequiredArgsConstructor
public class AdminQuizService {

    private final QuizService quizService;
    private final HomeCache homeCache;

    public AdminQuizDetailResponse createQuiz(AdminQuizCreateRequest request) {
        AdminQuizDetailResponse response = quizService.createQuiz(request);
        homeCache.evict();
        return response;
    }

    public AdminQuizDetailResponse getQuizDetail(Long quizId) {
        return quizService.getAdminQuizDetail(quizId);
    }

    public AdminQuizDetailResponse updateQuiz(Long quizId, AdminQuizUpdateRequest request) {
        AdminQuizDetailResponse response = quizService.updateQuiz(quizId, request);
        homeCache.evict();
        return response;
    }

    public AdminQuizDeleteResponse deleteQuiz(Long quizId) {
        AdminQuizDeleteResponse response = quizService.deleteQuiz(quizId);
        homeCache.evict();
        return response;
    }

    public Object getQuizzes(int page, int size, String status) {
        return quizService.getQuizzes(page, size, status);
    }
}
