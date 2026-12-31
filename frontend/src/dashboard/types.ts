import type { FatigueThermometer, StudyType } from "@/study/types";

export interface NextCycleTopic {
  topicId: string;
  topicName: string;
  subjectId: string;
  subjectName: string;
  subjectColorHex: string;
  externalQuestionsUrl: string | null;
}

export type ExamProjectionPaceStatus =
  | "ON_TRACK"
  | "BEHIND"
  | "COMPLETED"
  | "NO_EXAM_DATE"
  | "NO_TOPICS"
  | "EXAM_PASSED"
  | "EXAM_TODAY";

export interface ExamProjection {
  examDate: string | null;
  daysUntilExam: number | null;
  totalTopicsCount: number;
  completedTopicsCount: number;
  pendingTopicsCount: number;
  completionPercentage: number;
  estimatedDaysToFinish: number | null;
  projectedCompletionDate: string | null;
  requiredMinutesPerWeek: number | null;
  paceStatus: ExamProjectionPaceStatus;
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
  examProjection?: ExamProjection | null;
}

export type AnalyticsRangeQuery =
  | "week"
  | "month"
  | "quarter"
  | "year"
  | "all"
  | "custom";

export type AnalyticsRange =
  | "WEEK"
  | "MONTH"
  | "QUARTER"
  | "YEAR"
  | "ALL"
  | "CUSTOM";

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

export interface SubjectStudyDistribution {
  subjectId: string;
  subjectName: string;
  subjectColorHex: string;
  totalDurationSeconds: number;
  totalMinutes: number;
  hours: number;
  percentage: number;
  sessionCount: number;
  questionsAttempted: number;
  questionsCorrect: number;
  accuracyRate: number | null;
}

export interface StudyTypeDistribution {
  studyType: StudyType;
  label: string;
  totalDurationSeconds: number;
  totalMinutes: number;
  hours: number;
  percentage: number;
  sessionCount: number;
  questionsAttempted: number;
  questionsCorrect: number;
  accuracyRate: number | null;
}

export interface DurationHistogramBin {
  key: string;
  label: string;
  minMinutes: number;
  maxMinutesExclusive: number | null;
  sessionCount: number;
  totalDurationSeconds: number;
  totalHours: number;
  sessionPercentage: number;
  accuracyRate: number | null;
}

export interface TimelineSubjectSegment {
  subjectId: string;
  subjectName: string;
  subjectColorHex: string;
  totalMinutes: number;
  hours: number;
}

export interface TimelineBucket {
  key: string;
  label: string;
  startDate: string;
  endDate: string;
  totalMinutes: number;
  totalHours: number;
  segments: TimelineSubjectSegment[];
}

export interface TopicStudyDistribution {
  topicId: string;
  topicName: string;
  subjectId: string;
  subjectName: string;
  totalDurationSeconds: number;
  totalMinutes: number;
  hours: number;
  percentage: number;
  sessionCount: number;
  questionsAttempted: number;
  questionsCorrect: number;
  accuracyRate: number | null;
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
  hoursBySubject?: SubjectStudyDistribution[];
  hoursByStudyType?: StudyTypeDistribution[];
  durationHistogram?: DurationHistogramBin[];
  fatigueThermometer?: FatigueThermometer;
  stackedTimeline?: TimelineBucket[];
  hoursByTopic?: TopicStudyDistribution[];
}
