import { isSafeExternalUrl } from "@/plans/types";
import type { ImportedScoreboardSource } from "@/study/scoreboardImport";

export const APROVAFLOW_IMPORT_FLASHCARD_MESSAGE_TYPE = "APROVAFLOW_IMPORT_FLASHCARD";

export interface ImportedFlashcardDraft {
  source: ImportedScoreboardSource;
  summary: string;
  answer: string | null;
  details: string | null;
  sourceUrl: string | null;
}

function isSupportedSource(value: unknown): value is ImportedScoreboardSource {
  return value === "TEC_CONCURSOS" || value === "QCONCURSOS";
}

function sanitizeText(value: unknown, maxLength: number): string | null {
  if (typeof value !== "string") {
    return null;
  }
  const normalized = value.replace(/\s+/g, " ").trim();
  if (!normalized) {
    return null;
  }
  return normalized.slice(0, maxLength);
}

function sanitizeSourceUrl(value: unknown): string | null {
  if (typeof value !== "string") {
    return null;
  }
  const trimmed = value.trim();
  if (!trimmed || !isSafeExternalUrl(trimmed)) {
    return null;
  }
  return trimmed;
}

export function parseImportedFlashcardFromSearch(search: string): ImportedFlashcardDraft | null {
  const params = new URLSearchParams(search);
  if (params.get("importFlashcard") !== "1") {
    return null;
  }
  const source = params.get("source");
  if (!isSupportedSource(source)) {
    return null;
  }
  const summary = sanitizeText(params.get("summary"), 600);
  if (!summary) {
    return null;
  }
  return {
    source,
    summary,
    answer: sanitizeText(params.get("answer"), 500),
    details: sanitizeText(params.get("details"), 2000),
    sourceUrl: sanitizeSourceUrl(params.get("sourceUrl")),
  };
}

export function parseImportedFlashcardMessage(data: unknown): ImportedFlashcardDraft | null {
  if (typeof data !== "object" || data === null) {
    return null;
  }
  const record = data as { type?: unknown; payload?: unknown };
  if (record.type !== APROVAFLOW_IMPORT_FLASHCARD_MESSAGE_TYPE) {
    return null;
  }
  if (typeof record.payload !== "object" || record.payload === null) {
    return null;
  }
  const payload = record.payload as {
    source?: unknown;
    summary?: unknown;
    answer?: unknown;
    details?: unknown;
    sourceUrl?: unknown;
  };
  if (!isSupportedSource(payload.source)) {
    return null;
  }
  const summary = sanitizeText(payload.summary, 600);
  if (!summary) {
    return null;
  }
  return {
    source: payload.source,
    summary,
    answer: sanitizeText(payload.answer, 500),
    details: sanitizeText(payload.details, 2000),
    sourceUrl: sanitizeSourceUrl(payload.sourceUrl),
  };
}
