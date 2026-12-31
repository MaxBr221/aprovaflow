export type StudyType = "THEORY" | "REVIEW" | "QUESTIONS" | "LAW";
export type ReviewStatus = "CRITICAL" | "ATTENTION" | "MASTERED";

export interface StudySession {
  id: string;
  topicId: string;
  topicName?: string | null;
  subjectId?: string | null;
  subjectName?: string | null;
  subjectColorHex?: string | null;
  planId?: string | null;
  planName?: string | null;
  studyType: StudyType;
  durationSeconds: number;
  questionsAttempted: number;
  questionsCorrect: number;
  accuracyRate: number | null;
  startedAt: string;
  finishedAt: string;
  createdAt: string;
}

export interface UpdateStudySessionPayload {
  topicId?: string;
  studyType?: StudyType;
  durationSeconds?: number;
  questionsAttempted?: number;
  questionsCorrect?: number;
  startedAt?: string;
  finishedAt?: string;
}

export interface DeletedStudySessionResponse {
  deletedSessionId: string;
  currentStreakDays: number;
  lastStudyDate: string | null;
}

export interface ReviewScheduleSummary {
  id: string;
  topicId: string;
  accuracyRate: number | null;
  status: ReviewStatus;
  lastStudiedAt: string;
  nextReviewDate: string;
}

export interface RecordStudySessionPayload {
  topicId: string;
  studyType: StudyType;
  durationSeconds: number;
  questionsAttempted: number;
  questionsCorrect: number;
  startedAt: string;
  finishedAt: string;
}

export type FatigueLevel =
  | "INSUFFICIENT_DATA"
  | "NORMAL"
  | "ATTENTION"
  | "HIGH_FATIGUE";

export interface FatigueAlert {
  level: FatigueLevel;
  continuousMinutes: number;
  baselineAccuracyRate: number | null;
  currentAccuracyRate: number | null;
  accuracyDropPoints: number | null;
  message: string;
}

export interface FatigueThermometer {
  level: FatigueLevel;
  alertTriggered: boolean;
  thresholdMinutes: number;
  maxContinuousMinutes: number;
  baselineQuestionsAttempted: number;
  baselineAccuracyRate: number | null;
  prolongedQuestionsAttempted: number;
  prolongedAccuracyRate: number | null;
  accuracyDropPoints: number | null;
  message: string;
}

export interface RecordedStudySessionResponse {
  session: StudySession;
  reviewSchedule: ReviewScheduleSummary;
  currentStreakDays: number;
  lastStudyDate: string;
  fatigueAlert: FatigueAlert | null;
}

export interface ReviewItem {
  id: string;
  topicId: string;
  topicName: string;
  externalQuestionsUrl: string | null;
  subjectId: string;
  subjectName: string;
  subjectColorHex: string;
  planId: string;
  planName: string;
  accuracyRate: number | null;
  status: ReviewStatus;
  lastStudiedAt: string;
  nextReviewDate: string;
  totalQuestionsAttempted: number;
  totalQuestionsCorrect: number;
  dueToday: boolean;
  overdue: boolean;
}

export interface ReviewCounts {
  critical: number;
  attention: number;
  mastered: number;
  dueToday: number;
}

export interface ReviewsResponse {
  counts: ReviewCounts;
  grouped: Record<ReviewStatus, ReviewItem[]>;
  items: ReviewItem[];
}

export const STUDY_TYPE_OPTIONS: ReadonlyArray<{
  value: StudyType;
  label: string;
}> = [
  { value: "THEORY", label: "Teoria" },
  { value: "REVIEW", label: "Revisão" },
  { value: "QUESTIONS", label: "Questões" },
  { value: "LAW", label: "Lei Seca" },
];

export const STUDY_TYPE_LABELS = Object.fromEntries(
  STUDY_TYPE_OPTIONS.map((option) => [option.value, option.label]),
) as Record<StudyType, string>;

export const REVIEW_STATUS_LABELS: Record<ReviewStatus, string> = {
  CRITICAL: "Crítico",
  ATTENTION: "Atenção",
  MASTERED: "Dominado",
};
