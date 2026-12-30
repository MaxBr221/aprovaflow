import { apiClient } from "@/lib/api";
import type { AnalyticsRangeQuery, AnalyticsResponse } from "./types";

export async function getAnalytics(
  range: AnalyticsRangeQuery,
  signal?: AbortSignal,
): Promise<AnalyticsResponse> {
  const response = await apiClient.get<AnalyticsResponse>("/api/v1/analytics", {
    params: { range },
    signal,
  });
  return response.data;
}
