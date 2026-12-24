package com.swyp.picke.domain.admin.service;

import com.swyp.picke.domain.admin.dto.poll.request.AdminPollCreateRequest;
import com.swyp.picke.domain.admin.dto.poll.request.AdminPollUpdateRequest;
import com.swyp.picke.domain.admin.dto.poll.response.AdminPollDeleteResponse;
import com.swyp.picke.domain.admin.dto.poll.response.AdminPollDetailResponse;
import com.swyp.picke.domain.home.service.HomeCache;
import com.swyp.picke.domain.poll.service.PollService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 홈에 보이는 내용을 바꾸는 작업은 끝난 뒤 홈 캐시를 지운다 (#811). */
@Service
@RequiredArgsConstructor
public class AdminPollService {

    private final PollService pollService;
    private final HomeCache homeCache;

    public AdminPollDetailResponse createPoll(AdminPollCreateRequest request) {
        AdminPollDetailResponse response = pollService.createPoll(request);
        homeCache.evict();
        return response;
    }

    public AdminPollDetailResponse getPollDetail(Long pollId) {
        return pollService.getAdminPollDetail(pollId);
    }

    public AdminPollDetailResponse updatePoll(Long pollId, AdminPollUpdateRequest request) {
        AdminPollDetailResponse response = pollService.updatePoll(pollId, request);
        homeCache.evict();
        return response;
    }

    public AdminPollDeleteResponse deletePoll(Long pollId) {
        AdminPollDeleteResponse response = pollService.deletePoll(pollId);
        homeCache.evict();
        return response;
    }

    public Object getPolls(int page, int size, String status) {
        return pollService.getPolls(page, size, status);
    }
}
