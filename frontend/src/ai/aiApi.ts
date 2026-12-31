import type { AnalyticsRangeQuery } from "@/dashboard/types";
import { apiClient } from "@/lib/api";
import type { AiQuotaSummary, CriticalTopicSummary, TacticalPlan } from "@/ai/types";

export async function getAiQuota(signal?: AbortSignal): Promise<AiQuotaSummary> {
  const response = await apiClient.get<AiQuotaSummary>("/api/v1/ai/quota", { signal });
  return response.data;
}

export async function generateTacticalPlan(range: AnalyticsRangeQuery): Promise<TacticalPlan> {
  const response = await apiClient.post<TacticalPlan>("/api/v1/ai/tactical-plan", null, {
    params: { range },
  });
  return response.data;
}

export async function generateCriticalTopicSummary(
  topicId: string,
): Promise<CriticalTopicSummary> {
  const response = await apiClient.post<CriticalTopicSummary>(
    `/api/v1/ai/critical-topics/${topicId}/summary`,
  );
  return response.data;
}
