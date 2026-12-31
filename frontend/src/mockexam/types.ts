export type MockExamScoringMode = "CEBRASPE" | "MULTIPLE_CHOICE" | "CUSTOM";

export const MAX_MOCK_EXAM_QUESTIONS = 10_000;

export const MOCK_EXAM_SCORING_OPTIONS: ReadonlyArray<{
  value: MockExamScoringMode;
  label: string;
}> = [
  { value: "CEBRASPE", label: "Certo / Errado (Cebraspe · -1,00)" },
  { value: "MULTIPLE_CHOICE", label: "Múltipla escolha (sem desconto)" },
  { value: "CUSTOM", label: "Penalidade personalizada" },
];

export const MOCK_EXAM_SCORING_LABELS: Record<MockExamScoringMode, string> = {
  CEBRASPE: "Certo / Errado",
  MULTIPLE_CHOICE: "Múltipla escolha",
  CUSTOM: "Personalizada",
};

export const MOCK_EXAM_FIXED_PENALTIES: Record<
  MockExamScoringMode,
  number | null
> = {
  CEBRASPE: 1,
  MULTIPLE_CHOICE: 0,
  CUSTOM: null,
};

export interface MockExam {
  id: string;
  planId: string;
  title: string;
  takenOn: string;
  scoringMode: MockExamScoringMode;
  wrongPenalty: number;
  totalQuestions: number;
  correctAnswers: number;
  wrongAnswers: number;
  blankAnswers: number;
  rawScore: number;
  netScore: number;
  netPercentage: number;
  durationMinutes: number | null;
  notes: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface MockExamOverview {
  planId: string | null;
  planName: string | null;
  planExamDate: string | null;
  daysUntilExam: number | null;
  totalMockExams: number;
  latestNetScore: number | null;
  bestNetScore: number | null;
  averageNetPercentage: number | null;
  scoreDeltaSinceFirst: number | null;
  items: MockExam[];
}

export interface SaveMockExamPayload {
  planId: string;
  title: string;
  takenOn: string;
  scoringMode: MockExamScoringMode;
  wrongPenalty: number | null;
  totalQuestions: number;
  correctAnswers: number;
  wrongAnswers: number;
  blankAnswers: number;
  durationMinutes: number | null;
  notes: string | null;
}
