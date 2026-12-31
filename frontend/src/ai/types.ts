import type { FatigueLevel } from "@/study/types";

export type AiModelTier = "ECONOMIC" | "STANDARD";

export interface AiOperationQuota {
  used: number;
  limit: number;
  remaining: number;
}

export interface AiQuotaSummary {
  planType: "FREE" | "PRO";
  emailVerified: boolean;
  aiConfigured: boolean;
  usageMonth: string;
  resetsAt: string;
  modelTier: AiModelTier;
  modelName: string;
  editalExtraction: AiOperationQuota;
  analysis: AiOperationQuota;
}

export interface TacticalSubjectPriority {
  subjectName: string;
  action: string;
  reason: string;
  suggestedHoursPercentage: number;
}

export interface TacticalMetricsSnapshot {
  totalHours: number;
  averageQuestionsPerHour: number;
  criticalTopicsCount: number;
  dueReviewsCount: number;
  fatigueLevel: FatigueLevel;
  activePlanName: string | null;
  daysUntilExam: number | null;
  latestMockExamNetPercentage: number | null;
}

export interface TacticalPlan {
  usageLogId: string;
  modelTier: AiModelTier;
  modelName: string;
  range: string;
  headline: string;
  summary: string;
  priorities: TacticalSubjectPriority[];
  weeklyActions: string[];
  fatigueGuidance: string;
  metricsSnapshot: TacticalMetricsSnapshot;
}

export interface CriticalTopicSummary {
  usageLogId: string;
  modelTier: AiModelTier;
  modelName: string;
  topicId: string;
  topicName: string;
  subjectName: string;
  accuracyRate: number | null;
  totalQuestionsAttempted: number;
  diagnosis: string;
  reviewChecklist: string[];
  memoryTraps: string[];
  practiceFocus: string;
}

export interface GeneratedFlashcardDraft {
  summary: string;
  answer: string | null;
  details: string | null;
  cardType: "BASIC" | "CLOZE";
}

export interface GenerateFlashcardsAiPayload {
  topicId?: string | null;
  sourceText: string;
  preferredType?: "BASIC" | "CLOZE" | null;
  maxCards?: number;
  imageBase64?: string;
  imageMimeType?: "image/png" | "image/jpeg" | "image/webp";
}

export interface GenerateFlashcardsAiResponse {
  usageLogId: string;
  modelTier: AiModelTier;
  modelName: string;
  cards: GeneratedFlashcardDraft[];
}

export type MiniMockExamBoardStyle = "CEBRASPE" | "MULTIPLE_CHOICE";

export interface GenerateMiniMockExamAiPayload {
  subjectId?: string | null;
  boardStyle: MiniMockExamBoardStyle;
  questionCount: number;
}

export interface MiniMockExamQuestion {
  topicId: string;
  topicName: string;
  subjectName: string;
  statement: string;
  options: string[];
  correctOptionIndex: number;
  explanation: string;
  trapHighlight: string | null;
}

export interface GenerateMiniMockExamAiResponse {
  usageLogId: string;
  modelTier: AiModelTier;
  modelName: string;
  boardStyle: MiniMockExamBoardStyle;
  questions: MiniMockExamQuestion[];
}
