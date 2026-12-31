import { apiClient } from "@/lib/api";
import type { AnalyticsRangeQuery, AnalyticsResponse } from "./types";

export interface AnalyticsQueryOptions {
  startDate?: string;
  endDate?: string;
  subjectId?: string;
  signal?: AbortSignal;
}

function isAbortSignal(
  value: AbortSignal | AnalyticsQueryOptions,
): value is AbortSignal {
  return (
    (typeof AbortSignal !== "undefined" && value instanceof AbortSignal) ||
    "aborted" in value
  );
}

export async function getAnalytics(
  range: AnalyticsRangeQuery,
  signalOrOptions?: AbortSignal | AnalyticsQueryOptions,
): Promise<AnalyticsResponse> {
  const options: AnalyticsQueryOptions =
    signalOrOptions === undefined
      ? {}
      : isAbortSignal(signalOrOptions)
        ? { signal: signalOrOptions }
        : signalOrOptions;

  const params: Record<string, string> = { range };
  if (options.startDate) {
    params.startDate = options.startDate;
  }
  if (options.endDate) {
    params.endDate = options.endDate;
  }
  if (options.subjectId) {
    params.subjectId = options.subjectId;
  }

  const response = await apiClient.get<AnalyticsResponse>("/api/v1/analytics", {
    params,
    signal: options.signal,
  });
  return response.data;
}
