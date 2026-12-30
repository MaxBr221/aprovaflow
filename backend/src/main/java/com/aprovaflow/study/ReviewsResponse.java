package com.aprovaflow.study;

import java.util.List;
import java.util.Map;

public record ReviewsResponse(
        ReviewCountsResponse counts,
        Map<ReviewStatus, List<ReviewItemResponse>> grouped,
        List<ReviewItemResponse> items) {}
