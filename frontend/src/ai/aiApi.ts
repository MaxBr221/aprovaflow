import type { AnalyticsRangeQuery } from "@/dashboard/types";
import { apiClient } from "@/lib/api";
import type {
  AiQuotaSummary,
  CriticalTopicSummary,
  GenerateFlashcardsAiPayload,
  GenerateFlashcardsAiResponse,
  GenerateMiniMockExamAiPayload,
  GenerateMiniMockExamAiResponse,
  TacticalPlan,
} from "@/ai/types";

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

export async function generateFlashcardsWithAi(
  payload: GenerateFlashcardsAiPayload,
): Promise<GenerateFlashcardsAiResponse> {
  const response = await apiClient.post<GenerateFlashcardsAiResponse>(
    "/api/v1/ai/flashcards/generate",
    payload,
  );
  return response.data;
}

export async function generateMiniMockExamWithAi(
  payload: GenerateMiniMockExamAiPayload,
): Promise<GenerateMiniMockExamAiResponse> {
  const response = await apiClient.post<GenerateMiniMockExamAiResponse>(
    "/api/v1/ai/mini-mock-exam/generate",
    payload,
  );
  return response.data;
}
