import { apiClient } from "@/lib/api";
import type { ReviewStatus, ReviewsResponse } from "./types";

export interface ListReviewsParams {
  status?: ReviewStatus;
  dueToday?: boolean;
}

export async function listReviews(
  params?: ListReviewsParams,
  signal?: AbortSignal,
): Promise<ReviewsResponse> {
  const queryParams: Record<string, string | boolean> = {};
  if (params?.status) {
    queryParams.status = params.status;
  }
  if (params?.dueToday) {
    queryParams.dueToday = true;
  }

  const response = await apiClient.get<ReviewsResponse>("/api/v1/reviews", {
    params: queryParams,
    signal,
  });
  return response.data;
}
