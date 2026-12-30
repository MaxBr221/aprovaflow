package com.aprovaflow.study;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReviewQueryService {

    private final ReviewScheduleRepository reviewScheduleRepository;
    private final Clock clock;

    public ReviewQueryService(ReviewScheduleRepository reviewScheduleRepository, Clock clock) {
        this.reviewScheduleRepository = reviewScheduleRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ReviewsResponse list(UUID currentUserId, String rawStatus, boolean dueTodayOnly) {
        ReviewStatus statusFilter = ReviewStatus.fromQueryParam(rawStatus);
        LocalDate todayUtc = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);

        List<ReviewItemResponse> allItems = reviewScheduleRepository
                .findReviewRowsByUserId(currentUserId)
                .stream()
                .map(row -> ReviewItemResponse.from(row, todayUtc))
                .toList();

        List<ReviewItemResponse> scopedByDueDate = dueTodayOnly
                ? allItems.stream().filter(ReviewItemResponse::dueToday).toList()
                : allItems;

        int criticalCount = 0;
        int attentionCount = 0;
        int masteredCount = 0;
        int dueTodayCount = 0;
        for (ReviewItemResponse item : scopedByDueDate) {
            switch (item.status()) {
                case CRITICAL -> criticalCount++;
                case ATTENTION -> attentionCount++;
                case MASTERED -> masteredCount++;
            }
            if (item.dueToday()) {
                dueTodayCount++;
            }
        }
        ReviewCountsResponse counts = new ReviewCountsResponse(
                criticalCount, attentionCount, masteredCount, dueTodayCount);

        List<ReviewItemResponse> filteredItems = statusFilter != null
                ? scopedByDueDate.stream().filter(item -> item.status() == statusFilter).toList()
                : scopedByDueDate;

        Map<ReviewStatus, List<ReviewItemResponse>> grouped = new EnumMap<>(ReviewStatus.class);
        for (ReviewStatus status : ReviewStatus.values()) {
            grouped.put(status, new ArrayList<>());
        }
        for (ReviewItemResponse item : filteredItems) {
            grouped.get(item.status()).add(item);
        }
        grouped.replaceAll((ignored, list) -> Collections.unmodifiableList(list));

        return new ReviewsResponse(
                counts,
                Collections.unmodifiableMap(grouped),
                filteredItems);
    }
}
