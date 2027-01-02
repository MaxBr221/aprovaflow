import { apiClient } from "@/lib/api";
import { isSafeExternalUrl } from "@/plans/types";
import type { PlanType } from "./types";

export type BillingCycle = "monthly" | "annual";

export interface CheckoutSessionResponse {
  sessionId: string;
  checkoutUrl: string;
}

export interface CustomerPortalSessionResponse {
  sessionId: string;
  portalUrl: string;
}

export interface SubscriptionStatusResponse {
  planType: PlanType;
  gateway: "STRIPE";
  status: "PENDING" | "ACTIVE" | "PAST_DUE" | "CANCELED" | "UNPAID";
  currentPeriodEnd: string | null;
}

export async function startProCheckout(
  billingCycle: BillingCycle = "annual",
): Promise<CheckoutSessionResponse> {
  const response = await apiClient.post<CheckoutSessionResponse>(
    "/api/v1/billing/checkout",
    { billingCycle },
  );
  return response.data;
}

export async function createCustomerPortalSession(): Promise<CustomerPortalSessionResponse> {
  const response = await apiClient.post<CustomerPortalSessionResponse>(
    "/api/v1/billing/portal",
  );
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
