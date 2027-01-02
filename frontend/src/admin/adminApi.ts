import type { AuthProviderType, PlanType } from "@/auth/types";
import { apiClient } from "@/lib/api";
import type { SupportTicketItem, SupportTicketStatus } from "@/support/supportApi";

export interface AdminOverview {
  totalUsers: number;
  paidProUsers: number;
  courtesyProUsers: number;
  freeUsers: number;
  openTickets: number;
  inProgressTickets: number;
  resolvedTickets: number;
  aiRequestsThisMonth: number;
}

export type CourtesyProAction =
  | "DAYS_7"
  | "DAYS_30"
  | "LIFETIME"
  | "REVOKE_TO_FREE";

export interface AdminUserItem {
  id: string;
  name: string;
  email: string;
  authProvider: AuthProviderType;
  emailVerified: boolean;
  planType: PlanType;
  hasActivePaidSubscription: boolean;
  proCourtesyExpiresAt: string | null;
  currentStreakDays: number;
  createdAt: string;
}

export interface ReplySupportTicketPayload {
  reply: string;
  status?: SupportTicketStatus;
}

export async function getAdminOverview(signal?: AbortSignal): Promise<AdminOverview> {
  const response = await apiClient.get<AdminOverview>("/api/v1/admin/overview", {
    signal,
  });
  return response.data;
}

export async function listAdminTickets(
  status?: SupportTicketStatus,
  signal?: AbortSignal,
): Promise<SupportTicketItem[]> {
  const response = await apiClient.get<SupportTicketItem[]>("/api/v1/admin/tickets", {
    params: status ? { status } : undefined,
    signal,
  });
  return response.data;
}

export async function replyAdminTicket(
  ticketId: string,
  payload: ReplySupportTicketPayload,
): Promise<SupportTicketItem> {
  const response = await apiClient.post<SupportTicketItem>(
    `/api/v1/admin/tickets/${ticketId}/reply`,
    payload,
  );
  return response.data;
}

export async function listAdminUsers(
  search?: string,
  signal?: AbortSignal,
): Promise<AdminUserItem[]> {
  const trimmed = search?.trim();
  const response = await apiClient.get<AdminUserItem[]>("/api/v1/admin/users", {
    params: trimmed ? { search: trimmed } : undefined,
    signal,
  });
  return response.data;
}

export async function grantAdminCourtesyPro(
  userId: string,
  action: CourtesyProAction,
): Promise<AdminUserItem> {
  const response = await apiClient.post<AdminUserItem>(
    `/api/v1/admin/users/${userId}/courtesy-pro`,
    { action },
  );
  return response.data;
}
