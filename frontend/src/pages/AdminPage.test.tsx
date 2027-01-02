import type { AxiosAdapter, InternalAxiosRequestConfig } from "axios";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, describe, expect, it, vi } from "vitest";
import App from "@/App";
import { AuthProvider } from "@/auth/AuthContext";
import { apiClient, setStoredAccessToken } from "@/lib/api";

function mockDesktopSidebar() {
  Object.defineProperty(window, "matchMedia", {
    writable: true,
    value: vi.fn((query: string) => ({
      matches: query.includes("768px"),
      media: query,
      onchange: null,
      addListener: () => {},
      removeListener: () => {},
      addEventListener: () => {},
      removeEventListener: () => {},
      dispatchEvent: () => false,
    })),
  });
}

function renderAdminApp(initialRoute: string) {
  setStoredAccessToken("valid-jwt");
  return render(
    <MemoryRouter initialEntries={[initialRoute]}>
      <AuthProvider googleClientId="test-client-id">
        <App />
      </AuthProvider>
    </MemoryRouter>,
  );
}

describe("Painel Admin (/admin)", () => {
  afterEach(() => {
    vi.restoreAllMocks();
    localStorage.clear();
  });

  it("oculta botão Painel Admin para estudante comum e redireciona /admin para /", async () => {
    mockDesktopSidebar();
    const adapter: AxiosAdapter = async (config: InternalAxiosRequestConfig) => {
      const url = config.url ?? "";
      const reply = (status: number, data: unknown) => ({
        status,
        statusText: String(status),
        headers: {},
        config,
        data,
      });

      if (url === "/api/v1/auth/me") {
        return reply(200, {
          id: "22222222-2222-2222-2222-222222222222",
          name: "Aluno Comum",
          email: "aluno@example.com",
          emailVerified: true,
          isAdmin: false,
          authProvider: "LOCAL",
          planType: "FREE",
          weeklyGoalMinutes: 600,
          currentStreakDays: 2,
          lastStudyDate: "2027-01-01",
          createdAt: "2026-12-26T12:00:00Z",
        });
      }
      if (url === "/api/v1/dashboard/today") {
        return reply(200, {
          hasActivePlan: false,
          activePlanId: null,
          activePlanName: null,
          nextTopic: null,
          dueReviewsCount: 0,
          weeklyStudiedMinutes: 0,
          weeklyGoalMinutes: 600,
          currentStreakDays: 2,
          examProjection: null,
        });
      }
      return reply(200, {});
    };
    apiClient.defaults.adapter = adapter;

    renderAdminApp("/admin");

    expect(await screen.findByRole("heading", { name: /^hoje$/i })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /painel admin/i })).not.toBeInTheDocument();
  });

  it("exibe métricas do SaaS para admin, responde chamado via Brevo e concede +30 dias Pro de cortesia", async () => {
    mockDesktopSidebar();
    const calls: Array<{ method: string; url: string; body: unknown }> = [];

    const adapter: AxiosAdapter = async (config: InternalAxiosRequestConfig) => {
      const method = (config.method ?? "get").toUpperCase();
      const url = config.url ?? "";
      const body = typeof config.data === "string" ? JSON.parse(config.data) : config.data;
      calls.push({ method, url, body });

      const reply = (status: number, data: unknown) => ({
        status,
        statusText: String(status),
        headers: {},
        config,
        data,
      });

      if (method === "GET" && url === "/api/v1/auth/me") {
        return reply(200, {
          id: "11111111-1111-1111-1111-111111111111",
          name: "Max Admin",
          email: "aprovaflow.br@gmail.com",
          emailVerified: true,
          isAdmin: true,
          authProvider: "LOCAL",
          planType: "PRO",
          weeklyGoalMinutes: 1200,
          currentStreakDays: 5,
          lastStudyDate: "2027-01-01",
          createdAt: "2026-12-26T12:00:00Z",
        });
      }
      if (method === "GET" && url === "/api/v1/dashboard/today") {
        return reply(200, {
          hasActivePlan: false,
          activePlanId: null,
          activePlanName: null,
          nextTopic: null,
          dueReviewsCount: 0,
          weeklyStudiedMinutes: 0,
          weeklyGoalMinutes: 1200,
          currentStreakDays: 5,
          examProjection: null,
        });
      }
      if (method === "GET" && url === "/api/v1/admin/overview") {
        return reply(200, {
          totalUsers: 48,
          paidProUsers: 9,
          courtesyProUsers: 3,
          freeUsers: 36,
          openTickets: 2,
          inProgressTickets: 1,
          resolvedTickets: 14,
          aiRequestsThisMonth: 128,
        });
      }
      if (method === "GET" && url.startsWith("/api/v1/admin/tickets")) {
        return reply(200, [
          {
            id: "cccccccc-cccc-cccc-cccc-cccccccccccc",
            requesterName: "Pedro Concurseiro",
            requesterEmail: "pedro@example.com",
            category: "QUESTION",
            subject: "Dúvida sobre mesclagem de editais",
            message: "Consigo juntar PF e PRF no Pro?",
            pageUrl: "/planos",
            status: "OPEN",
            adminReply: null,
            repliedAt: null,
            createdAt: "2027-01-02T13:00:00Z",
          },
        ]);
      }
      if (
        method === "POST" &&
        url === "/api/v1/admin/tickets/cccccccc-cccc-cccc-cccc-cccccccccccc/reply"
      ) {
        return reply(200, {
          id: "cccccccc-cccc-cccc-cccc-cccccccccccc",
          requesterName: "Pedro Concurseiro",
          requesterEmail: "pedro@example.com",
          category: "QUESTION",
          subject: "Dúvida sobre mesclagem de editais",
          message: "Consigo juntar PF e PRF no Pro?",
          pageUrl: "/planos",
          status: "RESOLVED",
          adminReply: "Sim, no Pro você mescla quantos editais quiser!",
          repliedAt: "2027-01-02T14:10:00Z",
          createdAt: "2027-01-02T13:00:00Z",
        });
      }
      if (method === "GET" && url.startsWith("/api/v1/admin/users")) {
        return reply(200, [
          {
            id: "dddddddd-dddd-dddd-dddd-dddddddddddd",
            name: "Camila Influencer",
            email: "camila@concursos.com",
            authProvider: "GOOGLE",
            emailVerified: true,
            planType: "FREE",
            hasActivePaidSubscription: false,
            proCourtesyExpiresAt: null,
            currentStreakDays: 10,
            createdAt: "2027-01-01T10:00:00Z",
          },
        ]);
      }
      if (
        method === "POST" &&
        url === "/api/v1/admin/users/dddddddd-dddd-dddd-dddd-dddddddddddd/courtesy-pro"
      ) {
        return reply(200, {
          id: "dddddddd-dddd-dddd-dddd-dddddddddddd",
          name: "Camila Influencer",
          email: "camila@concursos.com",
          authProvider: "GOOGLE",
          emailVerified: true,
          planType: "PRO",
          hasActivePaidSubscription: false,
          proCourtesyExpiresAt: "2027-02-01T14:10:00Z",
          currentStreakDays: 10,
          createdAt: "2027-01-01T10:00:00Z",
        });
      }
      return reply(200, {});
    };
    apiClient.defaults.adapter = adapter;

    renderAdminApp("/");

    const adminNavBtn = await screen.findByRole("button", { name: /painel admin/i });
    fireEvent.click(adminNavBtn);

    expect(
      await screen.findByRole("heading", { name: /painel administrativo/i }),
    ).toBeInTheDocument();
    expect(await screen.findByText("48")).toBeInTheDocument();
    expect(screen.getByText(/dúvida sobre mesclagem de editais/i)).toBeInTheDocument();

    const replyInput = screen.getByLabelText(
      /resposta para dúvida sobre mesclagem de editais/i,
    );
    fireEvent.change(replyInput, {
      target: { value: "Sim, no Pro você mescla quantos editais quiser!" },
    });
    fireEvent.click(screen.getByRole("button", { name: /enviar resposta por e-mail/i }));

    expect(
      await screen.findByText(/sim, no pro você mescla quantos editais quiser!/i),
    ).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /usuários e cortesia pro/i }));

    const userRow = await screen.findByText(/camila@concursos\.com/i);
    const userCard = userRow.closest("li") ?? userRow.parentElement;
    expect(userCard).not.toBeNull();

    fireEvent.click(
      within(userCard as HTMLElement).getByRole("button", { name: /\+30 dias pro/i }),
    );

    await waitFor(() => {
      expect(
        calls.some(
          (c) =>
            c.method === "POST" &&
            c.url === "/api/v1/admin/users/dddddddd-dddd-dddd-dddd-dddddddddddd/courtesy-pro" &&
            (c.body as { action?: string })?.action === "DAYS_30",
        ),
      ).toBe(true);
    });
    expect(await screen.findByText(/cortesia até/i)).toBeInTheDocument();
  });
});
