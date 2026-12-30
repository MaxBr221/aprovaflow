import { apiClient } from "@/lib/api";
import { isSafeExternalUrl } from "@/plans/types";
import type { PlanType } from "./types";

export interface CheckoutSessionResponse {
  sessionId: string;
  checkoutUrl: string;
}

export interface SubscriptionStatusResponse {
  planType: PlanType;
  gateway: "STRIPE";
  status: "PENDING" | "ACTIVE" | "PAST_DUE" | "CANCELED" | "UNPAID";
  currentPeriodEnd: string | null;
}

export async function startProCheckout(): Promise<CheckoutSessionResponse> {
  const response = await apiClient.post<CheckoutSessionResponse>("/api/v1/billing/checkout");
  return response.data;
}

export async function getSubscriptionStatus(
  signal?: AbortSignal,
): Promise<SubscriptionStatusResponse> {
  const response = await apiClient.get<SubscriptionStatusResponse>(
    "/api/v1/billing/subscription",
    { signal },
  );
  return response.data;
}

export function redirectToCheckoutUrl(url: string): void {
  if (!isSafeExternalUrl(url)) {
    throw new Error("URL de checkout inválida.");
  }
  window.location.assign(url);
}
