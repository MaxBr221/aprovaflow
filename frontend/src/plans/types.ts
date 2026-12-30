export type StudyPlanTemplateType = "POLICIAL" | "TRIBUNAIS" | "ADMINISTRATIVO";

export interface StudyPlan {
  id: string;
  name: string;
  description: string | null;
  examDate: string | null;
  active: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface SaveStudyPlanPayload {
  name: string;
  description: string | null;
  examDate: string | null;
}

export interface MergeStudyPlansPayload {
  sourcePlanIds: string[];
  name: string;
  description: string | null;
  examDate: string | null;
  activate: boolean;
}

export interface MergeStudyPlansResponse {
  plan: StudyPlan;
  sourcePlansCount: number;
  mergedSubjectsCount: number;
  mergedTopicsCount: number;
  deduplicatedSubjectsCount: number;
  deduplicatedTopicsCount: number;
}

export interface Subject {
  id: string;
  planId: string;
  name: string;
  colorHex: string;
  weight: number;
  cycleOrder: number;
  createdAt: string;
  updatedAt: string;
}

export interface SaveSubjectPayload {
  name: string;
  colorHex: string;
  weight: number;
}

export interface Topic {
  id: string;
  subjectId: string;
  name: string;
  externalQuestionsUrl: string | null;
  completed: boolean;
  sortOrder: number;
  createdAt: string;
  updatedAt: string;
}

export interface SaveTopicPayload {
  name: string;
  externalQuestionsUrl: string | null;
}

export const SUBJECT_COLOR_PRESETS = [
  "#2563EB",
  "#7C3AED",
  "#0EA5E9",
  "#10B981",
  "#DC2626",
  "#EA580C",
  "#F59E0B",
  "#6366F1",
] as const;

export function isSafeExternalUrl(url: string | null | undefined): url is string {
  if (!url) {
    return false;
  }
  try {
    const parsed = new URL(url);
    return parsed.protocol === "http:" || parsed.protocol === "https:";
  } catch {
    return false;
  }
}
