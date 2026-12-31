import { apiClient } from "@/lib/api";
import type {
  AuthActionMessageResponse,
  ForgotPasswordPayload,
  ResetPasswordPayload,
  VerifyEmailResponse,
} from "./types";

const inFlightVerifications = new Map<string, Promise<VerifyEmailResponse>>();

export function verifyEmailWithToken(rawToken: string): Promise<VerifyEmailResponse> {
  const token = rawToken.trim();
  const existing = inFlightVerifications.get(token);
  if (existing) {
    return existing;
  }

  const request = apiClient
    .post<VerifyEmailResponse>("/api/v1/auth/verify-email", { token })
    .then((response) => response.data)
    .finally(() => {
      inFlightVerifications.delete(token);
    });

  inFlightVerifications.set(token, request);
  return request;
}

export async function resendVerification(email?: string): Promise<AuthActionMessageResponse> {
  const trimmedEmail = email?.trim();
  const payload = trimmedEmail ? { email: trimmedEmail } : {};
  const response = await apiClient.post<AuthActionMessageResponse>(
    "/api/v1/auth/resend-verification",
    payload,
  );
  return response.data;
}

export async function forgotPassword(
  payload: ForgotPasswordPayload,
): Promise<AuthActionMessageResponse> {
  const response = await apiClient.post<AuthActionMessageResponse>(
    "/api/v1/auth/forgot-password",
    { email: payload.email.trim() },
  );
  return response.data;
}

export async function resetPassword(
  payload: ResetPasswordPayload,
): Promise<AuthActionMessageResponse> {
  const response = await apiClient.post<AuthActionMessageResponse>(
    "/api/v1/auth/reset-password",
    { token: payload.token.trim(), newPassword: payload.newPassword },
  );
  return response.data;
}
