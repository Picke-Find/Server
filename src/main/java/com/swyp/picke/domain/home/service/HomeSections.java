package com.swyp.picke.domain.home.service;

import com.swyp.picke.domain.home.dto.response.HomeBestBattleResponse;
import com.swyp.picke.domain.home.dto.response.HomeEditorPickResponse;
import com.swyp.picke.domain.home.dto.response.HomeMostDiscussedBattleResponse;
import com.swyp.picke.domain.home.dto.response.HomeNewBattleResponse;
import com.swyp.picke.domain.home.dto.response.HomeResponse;
import com.swyp.picke.domain.home.dto.response.HomeTodayQuizResponse;
import com.swyp.picke.domain.home.dto.response.HomeTodayVoteResponse;
import com.swyp.picke.domain.home.dto.response.HomeTrendingResponse;
import java.util.List;

/**
 * 홈 응답 중 사용자와 상관없는 부분. Redis 에 JSON 으로 캐시한다 (#811).
 * 사용자별 값(newNotice)은 넣지 않는다.
 */
public record HomeSections(
        List<HomeEditorPickResponse> editorPicks,
        List<HomeTrendingResponse> trendingBattles,
        List<HomeBestBattleResponse> bestBattles,
        List<HomeMostDiscussedBattleResponse> mostDiscussedBattles,
        List<HomeTodayQuizResponse> todayQuizzes,
        List<HomeTodayVoteResponse> todayVotes,
        List<HomeNewBattleResponse> newBattles
) {

    public HomeResponse toResponse(boolean newNotice) {
        return new HomeResponse(
                newNotice,
                editorPicks,
                trendingBattles,
                bestBattles,
                mostDiscussedBattles,
                todayQuizzes,
                todayVotes,
                newBattles
        );
    }
}
