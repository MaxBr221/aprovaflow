import { apiClient } from "@/lib/api";

export type SupportTicketCategory =
  | "QUESTION"
  | "BUG"
  | "FEEDBACK"
  | "BILLING"
  | "OTHER";

export type SupportTicketStatus = "OPEN" | "IN_PROGRESS" | "RESOLVED";

export interface CreateSupportTicketPayload {
  requesterName?: string;
  requesterEmail?: string;
  category: SupportTicketCategory;
  subject: string;
  message: string;
  pageUrl?: string;
}

export interface SupportTicketItem {
  id: string;
  requesterName: string;
  requesterEmail: string;
  category: SupportTicketCategory;
  subject: string;
  message: string;
  pageUrl: string | null;
  status: SupportTicketStatus;
  adminReply?: string | null;
  repliedAt?: string | null;
  createdAt: string;
}

export const SUPPORT_CATEGORY_LABELS: Record<SupportTicketCategory, string> = {
  QUESTION: "Dúvida geral",
  BUG: "Problema / Bug",
  FEEDBACK: "Sugestão de melhoria",
  BILLING: "Planos e assinatura",
  OTHER: "Outro assunto",
};

export const SUPPORT_STATUS_LABELS: Record<SupportTicketStatus, string> = {
  OPEN: "Recebido",
  IN_PROGRESS: "Em análise",
  RESOLVED: "Respondido",
};

export async function createSupportTicket(
  payload: CreateSupportTicketPayload,
): Promise<SupportTicketItem> {
  const response = await apiClient.post<SupportTicketItem>(
    "/api/v1/support/tickets",
    payload,
  );
  return response.data;
}

export async function listMySupportTickets(
  signal?: AbortSignal,
): Promise<SupportTicketItem[]> {
  const response = await apiClient.get<SupportTicketItem[]>(
    "/api/v1/support/tickets/me",
    { signal },
  );
  return response.data;
}
