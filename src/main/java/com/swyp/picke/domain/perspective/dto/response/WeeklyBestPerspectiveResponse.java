package com.swyp.picke.domain.perspective.dto.response;

import java.time.LocalDate;
import java.util.List;

public record WeeklyBestPerspectiveResponse(
        LocalDate weekStart,
        LocalDate weekEnd,
        List<Item> items
) {
    public record Item(
            Long perspectiveId,
            Long battleId,
            String battleTitle,
            String content,
            OptionSummary option,
            long likeCount,
            boolean participated
    ) {}

    /** 관점 작성자가 고른 선택지. 다른 관점 API 의 option 과 같은 형태. */
    public record OptionSummary(Long optionId, String label, String title, String stance) {}
}
