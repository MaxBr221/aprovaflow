import { apiClient } from "@/lib/api";
import type {
  DeletedStudySessionResponse,
  RecordedStudySessionResponse,
  RecordStudySessionPayload,
  StudySession,
  UpdateStudySessionPayload,
} from "./types";

export async function recordStudySession(
  payload: RecordStudySessionPayload,
): Promise<RecordedStudySessionResponse> {
  const response = await apiClient.post<RecordedStudySessionResponse>(
    "/api/v1/sessions",
    payload,
  );
  return response.data;
}

export async function listStudySessions(signal?: AbortSignal): Promise<StudySession[]> {
  const response = await apiClient.get<StudySession[]>("/api/v1/sessions", { signal });
  return response.data;
}

export async function updateStudySession(
  sessionId: string,
  payload: UpdateStudySessionPayload,
): Promise<RecordedStudySessionResponse> {
  const response = await apiClient.patch<RecordedStudySessionResponse>(
    `/api/v1/sessions/${sessionId}`,
    payload,
  );
  return response.data;
}

export async function deleteStudySession(
  sessionId: string,
): Promise<DeletedStudySessionResponse> {
  const response = await apiClient.delete<DeletedStudySessionResponse>(
    `/api/v1/sessions/${sessionId}`,
  );
  return response.data;
}
