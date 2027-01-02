export type AuthProviderType = "LOCAL" | "GOOGLE";
export type PlanType = "FREE" | "PRO";
export type WeekdayKey =
  | "MONDAY"
  | "TUESDAY"
  | "WEDNESDAY"
  | "THURSDAY"
  | "FRIDAY"
  | "SATURDAY"
  | "SUNDAY";

export interface UserProfile {
  id: string;
  name: string;
  email: string;
  authProvider: AuthProviderType;
  emailVerified?: boolean;
  isAdmin?: boolean;
  planType: PlanType;
  proCourtesyExpiresAt?: string | null;
  weeklyGoalMinutes: number;
  currentStreakDays: number;
  lastStudyDate: string | null;
  restWeekdays?: WeekdayKey[];
  createdAt: string;
}

export interface VerifyEmailResponse {
  message: string;
  emailVerified: boolean;
}

export interface AuthActionMessageResponse {
  message: string;
}

export interface ForgotPasswordPayload {
  email: string;
}

export interface ResetPasswordPayload {
  token: string;
  newPassword: string;
}

export interface PlanEntitlements {
  planType: PlanType;
  maxPlans: number | null;
  currentPlansCount: number;
  canCreateMorePlans: boolean;
  sessionHistoryDays: number | null;
  allowedAnalyticsRanges: Array<"week" | "month" | "quarter" | "year">;
}

export interface LoginResponse {
  accessToken: string;
  tokenType: string;
  expiresIn: number;
  user: UserProfile;
}

export function isUserProfile(value: unknown): value is UserProfile {
  if (!value || typeof value !== "object") {
    return false;
  }
  const candidate = value as Record<string, unknown>;
  return (
    typeof candidate.id === "string" &&
    candidate.id.length > 0 &&
    typeof candidate.name === "string" &&
    typeof candidate.email === "string" &&
    (candidate.authProvider === "LOCAL" || candidate.authProvider === "GOOGLE") &&
    (!("emailVerified" in candidate) || typeof candidate.emailVerified === "boolean") &&
    (!("isAdmin" in candidate) || typeof candidate.isAdmin === "boolean") &&
    (candidate.planType === "FREE" || candidate.planType === "PRO") &&
    typeof candidate.weeklyGoalMinutes === "number" &&
    typeof candidate.currentStreakDays === "number" &&
    (candidate.lastStudyDate === null ||
      candidate.lastStudyDate === undefined ||
      typeof candidate.lastStudyDate === "string") &&
    typeof candidate.createdAt === "string"
  );
}

export function isLoginResponse(value: unknown): value is LoginResponse {
  if (!value || typeof value !== "object") {
    return false;
  }
  const candidate = value as Record<string, unknown>;
  return (
    typeof candidate.accessToken === "string" &&
    candidate.accessToken.trim().length > 0 &&
    isUserProfile(candidate.user)
  );
}
