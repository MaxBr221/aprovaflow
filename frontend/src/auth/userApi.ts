import { apiClient } from "@/lib/api";
import type { UserProfile, WeekdayKey } from "./types";

export interface UpdateUserProfilePayload {
  name?: string;
  weeklyGoalMinutes?: number;
  restWeekdays?: WeekdayKey[];
}

export async function updateUserProfile(
  payload: UpdateUserProfilePayload,
): Promise<UserProfile> {
  const response = await apiClient.patch<UserProfile>("/api/v1/users/me", payload);
  return response.data;
}
