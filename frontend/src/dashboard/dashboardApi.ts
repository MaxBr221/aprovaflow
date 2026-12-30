import { apiClient } from "@/lib/api";
import type { DashboardToday } from "./types";

export async function getDashboardToday(signal?: AbortSignal): Promise<DashboardToday> {
  const response = await apiClient.get<DashboardToday>("/api/v1/dashboard/today", {
    signal,
  });
  return response.data;
}
