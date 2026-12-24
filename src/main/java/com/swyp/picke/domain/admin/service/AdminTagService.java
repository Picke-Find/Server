package com.swyp.picke.domain.admin.service;

import com.swyp.picke.domain.admin.dto.tag.request.TagRequest;
import com.swyp.picke.domain.admin.dto.tag.response.TagDeleteResponse;
import com.swyp.picke.domain.admin.dto.tag.response.TagResponse;
import com.swyp.picke.domain.home.service.HomeCache;
import com.swyp.picke.domain.recommendation.service.PopularBattleCache;
import com.swyp.picke.domain.tag.service.TagService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 홈·추천에 보이는 내용을 바꾸는 작업은 끝난 뒤 홈 캐시(#811)와 추천 인기 후보 캐시(#812)를 지운다. */
@Service
@RequiredArgsConstructor
public class AdminTagService {

    private final TagService tagService;
    private final HomeCache homeCache;
    private final PopularBattleCache popularBattleCache;

    public TagResponse createTag(TagRequest request) {
        return tagService.createTag(request);
    }

    public TagResponse updateTag(Long tagId, TagRequest request) {
        TagResponse response = tagService.updateTag(tagId, request);
        homeCache.evict();
        popularBattleCache.evict();
        return response;
    }

    public TagDeleteResponse deleteTag(Long tagId) {
        TagDeleteResponse response = tagService.deleteTag(tagId);
        homeCache.evict();
        popularBattleCache.evict();
        return response;
    }
}
