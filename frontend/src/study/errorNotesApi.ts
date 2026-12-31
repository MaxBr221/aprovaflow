import { apiClient } from "@/lib/api";

export type FlashcardType = "BASIC" | "CLOZE";
export type FlashcardRating = "AGAIN" | "HARD" | "GOOD" | "EASY" | "DONE";

export interface TopicErrorNote {
  id: string;
  topicId: string;
  topicName: string | null;
  subjectId: string | null;
  subjectName: string | null;
  subjectColorHex: string | null;
  summary: string;
  details: string | null;
  questionUrl: string | null;
  resolved: boolean;
  resolvedAt: string | null;
  createdAt: string;
  updatedAt: string;
  cardType?: FlashcardType;
  answer?: string | null;
  easeFactor?: number;
  intervalDays?: number;
  repetitions?: number;
  lapses?: number;
  nextReviewDate?: string | null;
  lastReviewedAt?: string | null;
  dueToday?: boolean;
}

export interface TopicErrorNotesOverview {
  items: TopicErrorNote[];
  totalCount: number;
  pendingCount: number;
  maxNotes: number | null;
  canCreateMore: boolean;
  dueCount?: number;
}

export interface SaveTopicErrorNotePayload {
  summary: string;
  details?: string | null;
  questionUrl?: string | null;
  cardType?: FlashcardType;
  answer?: string | null;
}

export async function listTopicErrorNotes(
  topicId: string,
  signal?: AbortSignal,
): Promise<TopicErrorNote[]> {
  const response = await apiClient.get<TopicErrorNote[]>(
    `/api/v1/topics/${topicId}/error-notes`,
    { signal },
  );
  return response.data;
}

export async function listErrorNotesOverview(
  params?: { topicId?: string; resolved?: boolean; dueOnly?: boolean },
  signal?: AbortSignal,
): Promise<TopicErrorNotesOverview> {
  const response = await apiClient.get<TopicErrorNotesOverview>("/api/v1/error-notes", {
    params,
    signal,
  });
  return response.data;
}

export async function createTopicErrorNote(
  topicId: string,
  payload: SaveTopicErrorNotePayload,
): Promise<TopicErrorNote> {
  const response = await apiClient.post<TopicErrorNote>(
    `/api/v1/topics/${topicId}/error-notes`,
    payload,
  );
  return response.data;
}

export async function updateTopicErrorNote(
  noteId: string,
  payload: SaveTopicErrorNotePayload,
): Promise<TopicErrorNote> {
  const response = await apiClient.put<TopicErrorNote>(
    `/api/v1/error-notes/${noteId}`,
    payload,
  );
  return response.data;
}

export async function reviewErrorNoteFlashcard(
  noteId: string,
  rating: FlashcardRating,
): Promise<TopicErrorNote> {
  const response = await apiClient.post<TopicErrorNote>(
    `/api/v1/error-notes/${noteId}/review`,
    { rating },
  );
  return response.data;
}

export async function toggleErrorNoteResolved(noteId: string): Promise<TopicErrorNote> {
  const response = await apiClient.patch<TopicErrorNote>(
    `/api/v1/error-notes/${noteId}/toggle-resolved`,
  );
  return response.data;
}

export async function deleteTopicErrorNote(noteId: string): Promise<void> {
  await apiClient.delete(`/api/v1/error-notes/${noteId}`);
}
