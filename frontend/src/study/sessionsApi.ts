import { apiClient } from "@/lib/api";
import type {
  RecordedStudySessionResponse,
  RecordStudySessionPayload,
  StudySession,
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
