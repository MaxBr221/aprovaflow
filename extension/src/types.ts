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

export interface ImportDispatchResult {
  mode: "postMessage" | "updatedTab" | "createdTab";
  targetUrl: string;
}
