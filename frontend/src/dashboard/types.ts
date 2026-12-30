import type { FatigueThermometer } from "@/study/types";

export interface NextCycleTopic {
  topicId: string;
  topicName: string;
  subjectId: string;
  subjectName: string;
  subjectColorHex: string;
  externalQuestionsUrl: string | null;
}

export interface DashboardToday {
  hasActivePlan: boolean;
  activePlanId: string | null;
  activePlanName: string | null;
  nextTopic: NextCycleTopic | null;
  dueReviewsCount: number;
  weeklyStudiedMinutes: number;
  weeklyGoalMinutes: number;
  currentStreakDays: number;
}

export type AnalyticsRangeQuery = "week" | "month" | "quarter" | "year";

export type AnalyticsRange = "WEEK" | "MONTH" | "QUARTER" | "YEAR";

export interface DailyStudyHours {
  date: string;
  totalMinutes: number;
  hours: number;
  questionsAttempted?: number;
  questionsCorrect?: number;
  accuracyRate?: number | null;
}

export interface EvolutionPoint {
  key: string;
  label: string;
  startDate: string;
  endDate: string;
  totalMinutes: number;
  hours: number;
  questionsAttempted: number;
  questionsCorrect: number;
  accuracyRate: number | null;
}

export interface SubjectAccuracy {
  subjectId: string;
  subjectName: string;
  subjectColorHex: string;
  questionsAttempted: number;
  questionsCorrect: number;
  accuracyRate: number;
}

export interface AnalyticsResponse {
  range: AnalyticsRange;
  startDate: string;
  endDate: string;
  totalDurationSeconds: number;
  totalHours: number;
  totalQuestionsAttempted: number;
  totalQuestionsCorrect: number;
  averageQuestionsPerHour: number;
  dailyHours: DailyStudyHours[];
  weeklyEvolution?: EvolutionPoint[];
  monthlyEvolution?: EvolutionPoint[];
  subjectAccuracy: SubjectAccuracy[];
  fatigueThermometer?: FatigueThermometer;
}
