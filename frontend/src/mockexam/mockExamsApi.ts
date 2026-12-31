import { apiClient } from "@/lib/api";
import type {
  MockExam,
  MockExamOverview,
  SaveMockExamPayload,
} from "./types";

export async function getMockExamsOverview(
  planId?: string,
  signal?: AbortSignal,
): Promise<MockExamOverview> {
  const response = await apiClient.get<MockExamOverview>("/api/v1/mock-exams", {
    params: planId ? { planId } : undefined,
    signal,
  });
  return response.data;
}

export async function createMockExam(
  payload: SaveMockExamPayload,
): Promise<MockExam> {
  const response = await apiClient.post<MockExam>("/api/v1/mock-exams", payload);
  return response.data;
}

export async function updateMockExam(
  mockExamId: string,
  payload: SaveMockExamPayload,
): Promise<MockExam> {
  const response = await apiClient.put<MockExam>(
    `/api/v1/mock-exams/${mockExamId}`,
    payload,
  );
  return response.data;
}

export async function deleteMockExam(mockExamId: string): Promise<void> {
  await apiClient.delete(`/api/v1/mock-exams/${mockExamId}`);
}
