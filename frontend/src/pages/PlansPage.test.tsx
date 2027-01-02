import type { AxiosAdapter, InternalAxiosRequestConfig } from "axios";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, describe, expect, it, vi } from "vitest";
import App from "@/App";
import * as billingApi from "@/auth/billingApi";
import { AuthProvider } from "@/auth/AuthContext";
import { apiClient, setStoredAccessToken } from "@/lib/api";

function installPlansMock(planType: "FREE" | "PRO" = "FREE") {
  const calls: string[] = [];

  const adapter: AxiosAdapter = async (config: InternalAxiosRequestConfig) => {
    const url = config.url ?? "";
    const method = (config.method ?? "get").toUpperCase();
    calls.push(`${method} ${url}`);

    const reply = (status: number, data: unknown) => ({
      data,
      status,
      statusText: String(status),
      headers: {},
      config,
    });

    if (method === "GET" && url === "/api/v1/auth/me") {
      return reply(200, {
        id: "11111111-1111-1111-1111-111111111111",
        name: "Maria Concurseira",
        email: "maria@example.com",
        emailVerified: true,
        authProvider: "LOCAL",
        planType,
        weeklyGoalMinutes: 600,
        currentStreakDays: 5,
        lastStudyDate: "2026-12-30",
        createdAt: "2026-12-26T12:00:00Z",
      });
    }

    if (method === "GET" && url === "/api/v1/users/me/entitlements") {
      return reply(200, {
        planType,
        maxPlans: planType === "PRO" ? null : 1,
        currentPlansCount: 1,
        canCreateMorePlans: planType === "PRO",
        sessionHistoryDays: planType === "PRO" ? null : 7,
        allowedAnalyticsRanges:
          planType === "PRO" ? ["week", "month", "quarter", "year"] : ["week"],
      });
    }

    if (method === "GET" && url === "/api/v1/billing/subscription") {
      return reply(200, {
        planType,
        gateway: "STRIPE",
        status: planType === "PRO" ? "ACTIVE" : "CANCELED",
        currentPeriodEnd: planType === "PRO" ? "2027-01-31T00:00:00Z" : null,
      });
    }

    if (method === "GET" && url === "/api/v1/ai/quota") {
      return reply(200, {
        enabled: true,
        planType,
        editalExtraction: {
          used: 0,
          limit: planType === "PRO" ? 20 : 1,
          remaining: planType === "PRO" ? 20 : 1,
          modelTier: planType === "PRO" ? "STANDARD" : "ECONOMIC",
          model: planType === "PRO" ? "gemini-3.8-flash" : "gemini-3.5-flash-lite",
        },
        analysis: {
          used: 0,
          limit: planType === "PRO" ? 60 : 3,
          remaining: planType === "PRO" ? 60 : 3,
          modelTier: planType === "PRO" ? "STANDARD" : "ECONOMIC",
          model: planType === "PRO" ? "gemini-3.8-flash" : "gemini-3.5-flash-lite",
        },
      });
    }

    if (method === "POST" && url === "/api/v1/billing/checkout") {
      const payload =
        typeof config.data === "string"
          ? (JSON.parse(config.data) as { billingCycle?: string })
          : ((config.data as { billingCycle?: string } | undefined) ?? {});
      const suffix = payload.billingCycle === "monthly" ? "monthly" : "annual";
      return reply(201, {
        sessionId: `cs_test_${suffix}`,
        checkoutUrl: `https://checkout.stripe.com/c/pay/cs_test_${suffix}`,
      });
    }

    if (method === "POST" && url === "/api/v1/billing/portal") {
      return reply(201, {
        sessionId: "bps_test_planos",
        portalUrl: "https://billing.stripe.com/p/session/bps_test_planos",
      });
    }

    return reply(200, {});
  };

  apiClient.defaults.adapter = adapter;
  return calls;
}

function renderPlansRoute(initialRoute = "/planos") {
  setStoredAccessToken("valid-jwt");
  return render(
    <MemoryRouter initialEntries={[initialRoute]}>
      <AuthProvider googleClientId="test-client-id">
        <App />
      </AuthProvider>
    </MemoryRouter>,
  );
}

describe("Vitrine de Planos (/planos)", () => {
  afterEach(() => {
    vi.restoreAllMocks();
    localStorage.clear();
  });

  it("exibe comparativo Free vs Pro, alterna entre Anual e Mensal e inicia checkout Stripe", async () => {
    const calls = installPlansMock("FREE");
    const redirectSpy = vi
      .spyOn(billingApi, "redirectToCheckoutUrl")
      .mockImplementation(() => {});

    renderPlansRoute();

    const heading = await screen.findByRole("heading", {
      name: /planos e assinatura/i,
    });
    expect(heading).toBeInTheDocument();

    const proCard = screen.getByRole("region", { name: /plano pro/i });
    const freeCard = screen.getByRole("region", { name: /plano free/i });

    expect(freeCard).toHaveTextContent(/10 anotações no Caderno de Erros/i);
    expect(proCard).toHaveTextContent(/17,90/);
    expect(proCard).toHaveTextContent(/214,80/);

    expect(proCard).toHaveTextContent(/mini-simulado inédito/i);

    const cycleGroup = screen.getByRole("group", { name: /ciclo de cobrança/i });
    fireEvent.click(within(cycleGroup).getByRole("button", { name: /^mensal$/i }));

    expect(proCard).toHaveTextContent(/29,90/);

    fireEvent.click(within(proCard).getByRole("button", { name: /assinar pro agora/i }));

    await waitFor(() => {
      expect(redirectSpy).toHaveBeenCalledWith(
        "https://checkout.stripe.com/c/pay/cs_test_monthly",
      );
    });
    expect(calls).toContain("POST /api/v1/billing/checkout");

    fireEvent.click(within(cycleGroup).getByRole("button", { name: /anual/i }));
    fireEvent.click(within(proCard).getByRole("button", { name: /assinar pro agora/i }));

    await waitFor(() => {
      expect(redirectSpy).toHaveBeenCalledWith(
        "https://checkout.stripe.com/c/pay/cs_test_annual",
      );
    });
  });

  it("exibe estado ativo para usuário PRO, navega para /planos e abre Portal do Cliente Stripe", async () => {
    const calls = installPlansMock("PRO");
    const redirectSpy = vi
      .spyOn(billingApi, "redirectToCheckoutUrl")
      .mockImplementation(() => {});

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

    renderPlansRoute("/");

    const sidebarButton = await screen.findByRole("button", {
      name: /assinatura pro/i,
    });
    fireEvent.click(sidebarButton);

    const proCard = await screen.findByRole("region", { name: /plano pro/i });
    expect(proCard).toHaveTextContent(/seu plano pro está ativo/i);
    expect(
      within(proCard).queryByRole("button", { name: /assinar pro agora/i }),
    ).not.toBeInTheDocument();

    const portalButton = within(proCard).getByRole("button", {
      name: /gerenciar ou cancelar assinatura/i,
    });
    fireEvent.click(portalButton);

    await waitFor(() => {
      expect(redirectSpy).toHaveBeenCalledWith(
        "https://billing.stripe.com/p/session/bps_test_planos",
      );
    });
    expect(calls).toContain("POST /api/v1/billing/portal");
  });
});
