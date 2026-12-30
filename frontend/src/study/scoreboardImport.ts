import { isSafeExternalUrl } from "@/plans/types";

export const APROVAFLOW_IMPORT_MESSAGE_TYPE = "APROVAFLOW_IMPORT_SCOREBOARD";
const MAX_QUESTIONS_PER_IMPORT = 10000;

export type ImportedScoreboardSource = "TEC_CONCURSOS" | "QCONCURSOS";

export const IMPORTED_SOURCE_LABELS: Record<ImportedScoreboardSource, string> = {
  TEC_CONCURSOS: "Tec Concursos",
  QCONCURSOS: "Qconcursos",
};

export interface ImportedScoreboard {
  source: ImportedScoreboardSource;
  attempted: number;
  correct: number;
  sourceUrl: string | null;
}

export interface TopicLookupEntry {
  planId: string;
  subjectId: string;
  topicId: string;
  externalQuestionsUrl: string | null;
}

export function parseImportedScoreboardFromSearch(
  rawSearch: string,
): ImportedScoreboard | null {
  const params = new URLSearchParams(
    rawSearch.startsWith("?") ? rawSearch.slice(1) : rawSearch,
  );
  if (params.get("importScoreboard") !== "1") {
    return null;
  }

  return normalizeScoreboardFields({
    source: params.get("source"),
    attempted: parseStrictPositiveOrZeroInt(params.get("attempted")),
    correct: parseStrictPositiveOrZeroInt(params.get("correct")),
    sourceUrl: params.get("sourceUrl"),
  });
}

export function parseImportedScoreboardMessage(
  data: unknown,
): ImportedScoreboard | null {
  if (typeof data !== "object" || data === null) {
    return null;
  }
  const envelope = data as { type?: unknown; payload?: unknown };
  if (envelope.type !== APROVAFLOW_IMPORT_MESSAGE_TYPE) {
    return null;
  }
  if (typeof envelope.payload !== "object" || envelope.payload === null) {
    return null;
  }
  const payload = envelope.payload as Record<string, unknown>;
  return normalizeScoreboardFields({
    source: payload.source,
    attempted: payload.attempted,
    correct: payload.correct,
    sourceUrl: payload.sourceUrl,
  });
}

export function normalizeQuestionsUrlForMatch(
  rawUrl: string | null | undefined,
): string | null {
  if (!isSafeExternalUrl(rawUrl)) {
    return null;
  }
  try {
    const parsed = new URL(rawUrl.trim());
    const cleanPath = parsed.pathname.replace(/\/+$/, "") || "/";
    return `${parsed.origin.toLowerCase()}${cleanPath}${parsed.search}`;
  } catch {
    return null;
  }
}

export function findMatchingTopicLocation(
  sourceUrl: string | null | undefined,
  catalog: readonly TopicLookupEntry[],
): { planId: string; subjectId: string; topicId: string } | null {
  const targetNormalized = normalizeQuestionsUrlForMatch(sourceUrl);
  if (!targetNormalized) {
    return null;
  }

  for (const entry of catalog) {
    const candidateNormalized = normalizeQuestionsUrlForMatch(entry.externalQuestionsUrl);
    if (candidateNormalized && candidateNormalized === targetNormalized) {
      return {
        planId: entry.planId,
        subjectId: entry.subjectId,
        topicId: entry.topicId,
      };
    }
  }
  return null;
}

function parseStrictPositiveOrZeroInt(rawValue: string | null): number | null {
  if (rawValue === null || !/^\d+$/.test(rawValue.trim())) {
    return null;
  }
  const parsed = Number.parseInt(rawValue.trim(), 10);
  return Number.isSafeInteger(parsed) ? parsed : null;
}

function normalizeScoreboardFields(input: {
  source: unknown;
  attempted: unknown;
  correct: unknown;
  sourceUrl: unknown;
}): ImportedScoreboard | null {
  if (input.source !== "TEC_CONCURSOS" && input.source !== "QCONCURSOS") {
    return null;
  }
  if (
    typeof input.attempted !== "number" ||
    !Number.isInteger(input.attempted) ||
    input.attempted < 1 ||
    input.attempted > MAX_QUESTIONS_PER_IMPORT
  ) {
    return null;
  }
  if (
    typeof input.correct !== "number" ||
    !Number.isInteger(input.correct) ||
    input.correct < 0 ||
    input.correct > input.attempted
  ) {
    return null;
  }

  const safeUrl =
    typeof input.sourceUrl === "string" && isSafeExternalUrl(input.sourceUrl)
      ? input.sourceUrl.trim()
      : null;

  return {
    source: input.source,
    attempted: input.attempted,
    correct: input.correct,
    sourceUrl: safeUrl,
  };
}
