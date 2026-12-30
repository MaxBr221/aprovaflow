import { apiClient } from "@/lib/api";
import type { PlanEntitlements } from "./types";

export async function getMyEntitlements(signal?: AbortSignal): Promise<PlanEntitlements> {
  const response = await apiClient.get<PlanEntitlements>("/api/v1/users/me/entitlements", {
    signal,
  });
  return response.data;
}
