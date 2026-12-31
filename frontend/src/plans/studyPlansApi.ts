import { getAiQuota } from "@/ai/aiApi";
import { apiClient } from "@/lib/api";
import type {
  ExtractedStudyPlanDraft,
  ImportStudyPlanPayload,
  ImportStudyPlanResponse,
  MergeStudyPlansPayload,
  MergeStudyPlansResponse,
  SaveStudyPlanPayload,
  SaveSubjectPayload,
  SaveTopicPayload,
  StudyPlan,
  StudyPlanTemplateType,
  Subject,
  Topic,
} from "./types";

export async function listStudyPlans(signal?: AbortSignal): Promise<StudyPlan[]> {
  const response = await apiClient.get<StudyPlan[]>("/api/v1/plans", { signal });
  return response.data;
}

export async function createStudyPlan(payload: SaveStudyPlanPayload): Promise<StudyPlan> {
  const response = await apiClient.post<StudyPlan>("/api/v1/plans", payload);
  return response.data;
}

export async function createStudyPlanFromTemplate(
  type: StudyPlanTemplateType,
): Promise<StudyPlan> {
  const response = await apiClient.post<StudyPlan>(`/api/v1/plans/templates/${type}`);
  return response.data;
}

export async function mergeStudyPlans(
  payload: MergeStudyPlansPayload,
): Promise<MergeStudyPlansResponse> {
  const response = await apiClient.post<MergeStudyPlansResponse>(
    "/api/v1/plans/merge",
    payload,
  );
  return response.data;
}

export async function updateStudyPlan(
  planId: string,
  payload: SaveStudyPlanPayload,
): Promise<StudyPlan> {
  const response = await apiClient.put<StudyPlan>(`/api/v1/plans/${planId}`, payload);
  return response.data;
}

export async function activateStudyPlan(planId: string): Promise<StudyPlan> {
  const response = await apiClient.patch<StudyPlan>(`/api/v1/plans/${planId}/activate`);
  return response.data;
}

export async function deleteStudyPlan(planId: string): Promise<void> {
  await apiClient.delete(`/api/v1/plans/${planId}`);
}

export async function listSubjects(
  planId: string,
  signal?: AbortSignal,
): Promise<Subject[]> {
  const response = await apiClient.get<Subject[]>(`/api/v1/plans/${planId}/subjects`, {
    signal,
  });
  return response.data;
}

export async function createSubject(
  planId: string,
  payload: SaveSubjectPayload,
): Promise<Subject> {
  const response = await apiClient.post<Subject>(`/api/v1/plans/${planId}/subjects`, payload);
  return response.data;
}

export async function updateSubject(
  planId: string,
  subjectId: string,
  payload: SaveSubjectPayload,
): Promise<Subject> {
  const response = await apiClient.put<Subject>(
    `/api/v1/plans/${planId}/subjects/${subjectId}`,
    payload,
  );
  return response.data;
}

export async function reorderSubjects(
  planId: string,
  subjectIds: string[],
): Promise<Subject[]> {
  const response = await apiClient.patch<Subject[]>(
    `/api/v1/plans/${planId}/subjects/reorder`,
    { subjectIds },
  );
  return response.data;
}

export async function deleteSubject(planId: string, subjectId: string): Promise<void> {
  await apiClient.delete(`/api/v1/plans/${planId}/subjects/${subjectId}`);
}

export async function listTopics(subjectId: string, signal?: AbortSignal): Promise<Topic[]> {
  const response = await apiClient.get<Topic[]>(`/api/v1/subjects/${subjectId}/topics`, {
    signal,
  });
  return response.data;
}

export async function createTopic(
  subjectId: string,
  payload: SaveTopicPayload,
): Promise<Topic> {
  const response = await apiClient.post<Topic>(`/api/v1/subjects/${subjectId}/topics`, payload);
  return response.data;
}

export async function bulkCreateTopics(subjectId: string, rawText: string): Promise<Topic[]> {
  const response = await apiClient.post<Topic[]>(
    `/api/v1/subjects/${subjectId}/topics/bulk`,
    { rawText },
  );
  return response.data;
}

export async function updateTopic(
  subjectId: string,
  topicId: string,
  payload: SaveTopicPayload,
): Promise<Topic> {
  const response = await apiClient.put<Topic>(
    `/api/v1/subjects/${subjectId}/topics/${topicId}`,
    payload,
  );
  return response.data;
}

export async function toggleTopicComplete(subjectId: string, topicId: string): Promise<Topic> {
  const response = await apiClient.patch<Topic>(
    `/api/v1/subjects/${subjectId}/topics/${topicId}/toggle-complete`,
  );
  return response.data;
}

export async function deleteTopic(subjectId: string, topicId: string): Promise<void> {
  await apiClient.delete(`/api/v1/subjects/${subjectId}/topics/${topicId}`);
}

export { getAiQuota };

export async function extractStudyPlanWithAi(input: {
  rawText?: string;
  file?: File | null;
}): Promise<ExtractedStudyPlanDraft> {
  if (input.file) {
    const formData = new FormData();
    formData.append("file", input.file);
    const response = await apiClient.post<ExtractedStudyPlanDraft>(
      "/api/v1/plans/ai-extract",
      formData,
    );
    return response.data;
  }

  const response = await apiClient.post<ExtractedStudyPlanDraft>(
    "/api/v1/plans/ai-extract",
    { rawText: input.rawText ?? "" },
  );
  return response.data;
}

export async function importStudyPlanDraft(
  payload: ImportStudyPlanPayload,
): Promise<ImportStudyPlanResponse> {
  const response = await apiClient.post<ImportStudyPlanResponse>(
    "/api/v1/plans/import",
    payload,
  );
  return response.data;
}
