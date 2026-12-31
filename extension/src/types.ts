export type ScoreboardSource = "TEC_CONCURSOS" | "QCONCURSOS";

export interface ExtractedScoreboard {
  source: ScoreboardSource;
  sourceUrl: string;
  attempted: number;
  correct: number;
}

export interface ScoreboardImportPayload {
  source: ScoreboardSource;
  attempted: number;
  correct: number;
  sourceUrl: string | null;
}

export interface ExtractedQuestionDraft {
  source: ScoreboardSource;
  sourceUrl: string;
  summary: string;
  answer: string | null;
  details: string | null;
}

export interface FlashcardImportPayload {
  source: ScoreboardSource;
  sourceUrl: string | null;
  summary: string;
  answer?: string | null;
  details?: string | null;
}

export interface ImportDispatchResult {
  mode: "postMessage" | "updatedTab" | "createdTab";
  targetUrl: string;
}
