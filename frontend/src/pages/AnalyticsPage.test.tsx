import type { AxiosAdapter, InternalAxiosRequestConfig } from "axios";
import { AxiosError } from "axios";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import App from "@/App";
import * as billingApi from "@/auth/billingApi";
import { AuthProvider } from "@/auth/AuthContext";
import { apiClient, setStoredAccessToken } from "@/lib/api";

const SAMPLE_USER = {
  id: "11111111-1111-1111-1111-111111111111",
  name: "Maria Concurseira",
  email: "maria@example.com",
  authProvider: "LOCAL" as const,
  planType: "PRO" as const,
  weeklyGoalMinutes: 600,
  currentStreakDays: 4,
  lastStudyDate: "2026-12-28",
  createdAt: "2026-12-26T12:00:00Z",
};

interface MockAnalyticsPayload {
  range: "WEEK" | "MONTH" | "QUARTER" | "YEAR";
  startDate: string;
  endDate: string;
  totalDurationSeconds: number;
  totalHours: number;
  totalQuestionsAttempted: number;
  totalQuestionsCorrect: number;
  averageQuestionsPerHour: number;
  dailyHours: Array<{
    date: string;
    totalMinutes: number;
    hours: number;
    questionsAttempted?: number;
    questionsCorrect?: number;
    accuracyRate?: number | null;
  }>;
  weeklyEvolution?: Array<{
    key: string;
    label: string;
    startDate: string;
    endDate: string;
    totalMinutes: number;
    hours: number;
    questionsAttempted: number;
    questionsCorrect: number;
    accuracyRate: number | null;
  }>;
  monthlyEvolution?: Array<{
    key: string;
    label: string;
    startDate: string;
    endDate: string;
    totalMinutes: number;
    hours: number;
    questionsAttempted: number;
    questionsCorrect: number;
    accuracyRate: number | null;
  }>;
  subjectAccuracy: Array<{
    subjectId: string;
    subjectName: string;
    subjectColorHex: string;
    questionsAttempted: number;
    questionsCorrect: number;
    accuracyRate: number;
  }>;
  fatigueThermometer?: {
    level: "INSUFFICIENT_DATA" | "NORMAL" | "ATTENTION" | "HIGH_FATIGUE";
    alertTriggered: boolean;
    thresholdMinutes: number;
    maxContinuousMinutes: number;
    baselineQuestionsAttempted: number;
    baselineAccuracyRate: number | null;
    prolongedQuestionsAttempted: number;
    prolongedAccuracyRate: number | null;
    accuracyDropPoints: number | null;
    message: string;
  };
}

const WEEK_ANALYTICS: MockAnalyticsPayload = {
  range: "WEEK",
  startDate: "2026-12-22",
  endDate: "2026-12-28",
  totalDurationSeconds: 12600,
  totalHours: 3.5,
  totalQuestionsAttempted: 90,
  totalQuestionsCorrect: 65,
  averageQuestionsPerHour: 25.71,
  dailyHours: [
    { date: "2026-12-22", totalMinutes: 90, hours: 1.5 },
    { date: "2026-12-23", totalMinutes: 0, hours: 0 },
    { date: "2026-12-24", totalMinutes: 0, hours: 0 },
    { date: "2026-12-25", totalMinutes: 30, hours: 0.5 },
    { date: "2026-12-26", totalMinutes: 0, hours: 0 },
    { date: "2026-12-27", totalMinutes: 0, hours: 0 },
    { date: "2026-12-28", totalMinutes: 90, hours: 1.5 },
  ],
  subjectAccuracy: [
    {
      subjectId: "sub-penal",
      subjectName: "Direito Penal",
      subjectColorHex: "#DC2626",
      questionsAttempted: 30,
      questionsCorrect: 15,
      accuracyRate: 50.0,
    },
    {
      subjectId: "sub-port",
      subjectName: "Português",
      subjectColorHex: "#2563EB",
      questionsAttempted: 40,
      questionsCorrect: 36,
      accuracyRate: 90.0,
    },
  ],
};

const MONTH_ANALYTICS: MockAnalyticsPayload = {
  range: "MONTH",
  startDate: "2026-11-29",
  endDate: "2026-12-28",
  totalDurationSeconds: 18000,
  totalHours: 5.0,
  totalQuestionsAttempted: 110,
  totalQuestionsCorrect: 70,
  averageQuestionsPerHour: 22.0,
  dailyHours: [
    { date: "2026-12-18", totalMinutes: 90, hours: 1.5 },
    { date: "2026-12-22", totalMinutes: 90, hours: 1.5 },
    { date: "2026-12-25", totalMinutes: 30, hours: 0.5 },
    { date: "2026-12-28", totalMinutes: 90, hours: 1.5 },
  ],
  subjectAccuracy: [
    {
      subjectId: "sub-const",
      subjectName: "Direito Constitucional",
      subjectColorHex: "#7C3AED",
      questionsAttempted: 20,
      questionsCorrect: 5,
      accuracyRate: 25.0,
    },
    ...WEEK_ANALYTICS.subjectAccuracy,
  ],
};

function installAnalyticsMock(
  responses: Partial<Record<"week" | "month" | "quarter" | "year", MockAnalyticsPayload>>,
  requestedUrls?: string[],
  planType: "FREE" | "PRO" = "PRO",
) {
  const adapter: AxiosAdapter = async (config: InternalAxiosRequestConfig) => {
    const method = (config.method ?? "get").toUpperCase();
    const url = config.url ?? "";

    const reply = (status: number, data: unknown) => {
      if (status >= 400) {
        throw new AxiosError("HTTP error", "ERR_BAD_REQUEST", config, null, {
          data,
          status,
          statusText: "Error",
          headers: {},
          config,
        });
      }
      return {
        data,
        status,
        statusText: "OK",
        headers: {},
        config,
      };
    };

    if (method === "GET" && url === "/api/v1/auth/me") {
      return reply(200, { ...SAMPLE_USER, planType });
    }

    if (method === "GET" && url === "/api/v1/users/me/entitlements") {
      return reply(200, {
        planType,
        maxPlans: planType === "FREE" ? 1 : null,
        currentPlansCount: 1,
        canCreateMorePlans: planType === "PRO",
        sessionHistoryDays: planType === "FREE" ? 7 : null,
        allowedAnalyticsRanges:
          planType === "FREE" ? ["week"] : ["week", "month", "quarter", "year"],
      });
    }

    if (method === "POST" && url === "/api/v1/billing/checkout") {
      requestedUrls?.push(url);
      return reply(201, {
        sessionId: "cs_test_999",
        checkoutUrl: "https://checkout.stripe.com/c/pay/cs_test_999",
      });
    }

    if (method === "GET" && url.startsWith("/api/v1/analytics")) {
      const rangeParam =
        typeof config.params?.range === "string" ? config.params.range : "week";
      requestedUrls?.push(`${url}?range=${rangeParam}`);
      const payload =
        responses[rangeParam as "week" | "month" | "quarter" | "year"];
      if (!payload) {
        return reply(500, { detail: "Erro ao consultar métricas." });
      }
      return reply(200, payload);
    }

    return reply(404, { detail: `Rota não mapeada: ${method} ${url}` });
  };

  apiClient.defaults.adapter = adapter;
}

function renderAnalyticsRoute() {
  setStoredAccessToken("valid-jwt");
  return render(
    <MemoryRouter initialEntries={["/desempenho"]}>
      <AuthProvider googleClientId="test-client-id">
        <App />
      </AuthProvider>
    </MemoryRouter>,
  );
}

describe("Tela Desempenho (DAS-04)", () => {
  beforeEach(() => {
    localStorage.clear();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it("carrega métricas da semana, exibe gráfico Recharts, ranking do mais fraco ao mais forte, ritmo médio e alterna para Mês", async () => {
    const calls: string[] = [];
    installAnalyticsMock({ week: WEEK_ANALYTICS, month: MONTH_ANALYTICS }, calls);

    renderAnalyticsRoute();

    expect(await screen.findByRole("heading", { name: /^desempenho$/i })).toBeInTheDocument();

    const weekButton = screen.getByRole("button", { name: /^semana$/i });
    const monthButton = screen.getByRole("button", { name: /^mês$/i });
    expect(weekButton).toHaveAttribute("aria-pressed", "true");
    expect(monthButton).toHaveAttribute("aria-pressed", "false");

    // Cards de resumo e ritmo médio
    expect(await screen.findByText(/3,5 h/i)).toBeInTheDocument();
    expect(screen.getByText(/25,7 q\/h/i)).toBeInTheDocument();
    expect(screen.getByText(/65 de 90 acertos/i)).toBeInTheDocument();

    // Gráfico Recharts de horas líquidas por dia
    const chartRegion = screen.getByRole("region", { name: /horas líquidas por dia/i });
    expect(chartRegion).toBeInTheDocument();
    expect(chartRegion.querySelector(".recharts-wrapper, .recharts-responsive-container")).not.toBeNull();

    // Ranking de acerto por matéria ordenado da mais fraca para a mais forte
    const rankingRegion = screen.getByRole("region", { name: /ranking de acerto por matéria/i });
    const rankingItems = within(rankingRegion).getAllByRole("listitem");
    expect(rankingItems).toHaveLength(2);
    expect(rankingItems[0]).toHaveTextContent("Direito Penal");
    expect(rankingItems[0]).toHaveTextContent("50,0%");
    expect(rankingItems[0]).toHaveTextContent("15/30 questões");
    expect(rankingItems[1]).toHaveTextContent("Português");
    expect(rankingItems[1]).toHaveTextContent("90,0%");

    // Alterna para filtro Mês -> chama GET /api/v1/analytics com range=month
    fireEvent.click(monthButton);

    expect(await screen.findByText(/5,0 h/i)).toBeInTheDocument();
    expect(screen.getByText(/22,0 q\/h/i)).toBeInTheDocument();
    expect(monthButton).toHaveAttribute("aria-pressed", "true");
    expect(weekButton).toHaveAttribute("aria-pressed", "false");

    const updatedItems = within(rankingRegion).getAllByRole("listitem");
    expect(updatedItems).toHaveLength(3);
    expect(updatedItems[0]).toHaveTextContent("Direito Constitucional");
    expect(updatedItems[0]).toHaveTextContent("25,0%");
    expect(calls).toContain("/api/v1/analytics?range=week");
    expect(calls).toContain("/api/v1/analytics?range=month");
  }, 15000);

  it("exibe estados vazios orientativos com CTA para /foco e alerta acessível em caso de erro", async () => {
    const emptyWeek: MockAnalyticsPayload = {
      range: "WEEK",
      startDate: "2026-12-22",
      endDate: "2026-12-28",
      totalDurationSeconds: 0,
      totalHours: 0,
      totalQuestionsAttempted: 0,
      totalQuestionsCorrect: 0,
      averageQuestionsPerHour: 0,
      dailyHours: [
        { date: "2026-12-22", totalMinutes: 0, hours: 0 },
        { date: "2026-12-23", totalMinutes: 0, hours: 0 },
        { date: "2026-12-24", totalMinutes: 0, hours: 0 },
        { date: "2026-12-25", totalMinutes: 0, hours: 0 },
        { date: "2026-12-26", totalMinutes: 0, hours: 0 },
        { date: "2026-12-27", totalMinutes: 0, hours: 0 },
        { date: "2026-12-28", totalMinutes: 0, hours: 0 },
      ],
      subjectAccuracy: [],
    };

    installAnalyticsMock({ week: emptyWeek });

    renderAnalyticsRoute();

    expect(
      await screen.findByText(/nenhuma sessão de estudo registrada neste período/i),
    ).toBeInTheDocument();
    expect(screen.getByText(/0,0 h/i)).toBeInTheDocument();
    expect(screen.getByText(/0,0 q\/h/i)).toBeInTheDocument();
    expect(screen.getByText(/nenhuma questão respondida neste período/i)).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /iniciar sessão de estudo/i })).toHaveAttribute(
      "href",
      "/foco",
    );

    // Ao clicar em Mês sem payload disponível (erro 500 simulado), exibe alerta sem perder os filtros
    fireEvent.click(screen.getByRole("button", { name: /^mês$/i }));

    expect(await screen.findByRole("alert")).toHaveTextContent(/erro ao consultar métricas/i);
    expect(screen.getByRole("button", { name: /^semana$/i })).toBeInTheDocument();
  }, 15000);

  it("bloqueia períodos estendidos (Mês, Trimestre, Ano) para estudante no plano FREE com aviso Pro", async () => {
    const calls: string[] = [];
    installAnalyticsMock({ week: WEEK_ANALYTICS }, calls, "FREE");

    renderAnalyticsRoute();

    expect(await screen.findByText(/3,5 h/i)).toBeInTheDocument();
    expect(screen.getByText(/histórico estendido.*plano pro/i)).toBeInTheDocument();

    expect(screen.getByRole("button", { name: /^semana$/i })).toBeEnabled();
    expect(screen.getByRole("button", { name: /mês/i })).toBeDisabled();
    expect(screen.getByRole("button", { name: /trimestre/i })).toBeDisabled();
    expect(screen.getByRole("button", { name: /ano/i })).toBeDisabled();

    const redirectSpy = vi
      .spyOn(billingApi, "redirectToCheckoutUrl")
      .mockImplementation(() => {});
    fireEvent.click(screen.getByRole("button", { name: /assinar pro/i }));

    await waitFor(() => {
      expect(redirectSpy).toHaveBeenCalledWith(
        "https://checkout.stripe.com/c/pay/cs_test_999",
      );
    });
    expect(calls).toEqual(["/api/v1/analytics?range=week", "/api/v1/billing/checkout"]);
  }, 15000);

  it("exibe o card Termômetro de Fadiga com alerta e comparativo de acerto após 60 minutos", async () => {
    installAnalyticsMock({
      week: {
        ...WEEK_ANALYTICS,
        fatigueThermometer: {
          level: "HIGH_FATIGUE",
          alertTriggered: true,
          thresholdMinutes: 60,
          maxContinuousMinutes: 75,
          baselineQuestionsAttempted: 30,
          baselineAccuracyRate: 83.33,
          prolongedQuestionsAttempted: 15,
          prolongedAccuracyRate: 60.0,
          accuracyDropPoints: 23.33,
          message: "Fadiga alta detectada: queda de 23.33 p.p. no acerto após 60 minutos contínuos.",
        },
      },
    });

    renderAnalyticsRoute();

    const thermometer = await screen.findByRole("region", { name: /termômetro de fadiga/i });
    expect(thermometer).toHaveTextContent(/fadiga alta/i);
    expect(thermometer).toHaveTextContent(/75 min/i);
    expect(thermometer).toHaveTextContent(/83,3%/i);
    expect(thermometer).toHaveTextContent(/60,0%/i);
    expect(thermometer).toHaveTextContent(/-23,3 p\.p\./i);
    expect(thermometer).toHaveTextContent(/queda de 23\.33 p\.p\./i);
  }, 15000);

  it("alterna agrupamento entre Diário, Semanal (12 semanas) e Mensal (12 meses) mesmo no Free e exibe evolução da taxa de acerto", async () => {
    installAnalyticsMock(
      {
        week: {
          ...WEEK_ANALYTICS,
          dailyHours: [
            { date: "2026-12-22", totalMinutes: 90, hours: 1.5, questionsAttempted: 30, questionsCorrect: 15, accuracyRate: 50.0 },
            { date: "2026-12-23", totalMinutes: 0, hours: 0, questionsAttempted: 0, questionsCorrect: 0, accuracyRate: null },
            { date: "2026-12-24", totalMinutes: 0, hours: 0, questionsAttempted: 0, questionsCorrect: 0, accuracyRate: null },
            { date: "2026-12-25", totalMinutes: 30, hours: 0.5, questionsAttempted: 0, questionsCorrect: 0, accuracyRate: null },
            { date: "2026-12-26", totalMinutes: 0, hours: 0, questionsAttempted: 0, questionsCorrect: 0, accuracyRate: null },
            { date: "2026-12-27", totalMinutes: 0, hours: 0, questionsAttempted: 0, questionsCorrect: 0, accuracyRate: null },
            { date: "2026-12-28", totalMinutes: 90, hours: 1.5, questionsAttempted: 60, questionsCorrect: 50, accuracyRate: 83.33 },
          ],
          weeklyEvolution: [
            { key: "2026-10-12", label: "12/10", startDate: "2026-10-12", endDate: "2026-10-18", totalMinutes: 60, hours: 1.0, questionsAttempted: 0, questionsCorrect: 0, accuracyRate: null },
            { key: "2026-12-21", label: "21/12", startDate: "2026-12-21", endDate: "2026-12-27", totalMinutes: 120, hours: 2.0, questionsAttempted: 40, questionsCorrect: 26, accuracyRate: 65.0 },
            { key: "2026-12-28", label: "28/12", startDate: "2026-12-28", endDate: "2027-01-03", totalMinutes: 90, hours: 1.5, questionsAttempted: 60, questionsCorrect: 48, accuracyRate: 80.0 },
          ],
          monthlyEvolution: [
            { key: "2026-10", label: "out/26", startDate: "2026-10-01", endDate: "2026-10-31", totalMinutes: 240, hours: 4.0, questionsAttempted: 40, questionsCorrect: 22, accuracyRate: 55.0 },
            { key: "2026-11", label: "nov/26", startDate: "2026-11-01", endDate: "2026-11-30", totalMinutes: 360, hours: 6.0, questionsAttempted: 80, questionsCorrect: 58, accuracyRate: 72.5 },
            { key: "2026-12", label: "dez/26", startDate: "2026-12-01", endDate: "2026-12-31", totalMinutes: 210, hours: 3.5, questionsAttempted: 90, questionsCorrect: 72, accuracyRate: 80.0 },
          ],
        },
      },
      undefined,
      "FREE",
    );

    renderAnalyticsRoute();

    const dailyTab = await screen.findByRole("button", { name: /^diário$/i });
    const weeklyTab = screen.getByRole("button", { name: /^semanal$/i });
    const monthlyTab = screen.getByRole("button", { name: /^mensal$/i });

    expect(dailyTab).toHaveAttribute("aria-pressed", "true");
    expect(weeklyTab).toBeEnabled();
    expect(monthlyTab).toBeEnabled();

    const accuracyChart = screen.getByRole("region", { name: /evolução da taxa de acerto/i });
    expect(accuracyChart.querySelector(".recharts-wrapper, .recharts-responsive-container")).not.toBeNull();
    expect(accuracyChart).toHaveTextContent(/83,3%/i);

    fireEvent.click(weeklyTab);
    expect(weeklyTab).toHaveAttribute("aria-pressed", "true");
    const weeklyHoursChart = await screen.findByRole("region", { name: /horas líquidas por semana/i });
    expect(weeklyHoursChart).toHaveTextContent(/4,5 h/i);
    expect(weeklyHoursChart).toHaveTextContent(/3 semanas ativas/i);
    expect(accuracyChart).toHaveTextContent(/28\/12.*80,0%/i);

    fireEvent.click(monthlyTab);
    expect(monthlyTab).toHaveAttribute("aria-pressed", "true");
    const monthlyHoursChart = await screen.findByRole("region", { name: /horas líquidas por mês/i });
    expect(monthlyHoursChart).toHaveTextContent(/13,5 h/i);
    expect(monthlyHoursChart).toHaveTextContent(/3 meses ativos/i);
    expect(accuracyChart).toHaveTextContent(/dez\/26.*80,0%/i);
  }, 15000);

  it("permite alternar entre os 4 estilos de gráfico (Barras, Linha, Área e Combinado) e persiste a escolha", async () => {
    installAnalyticsMock({
      week: {
        ...WEEK_ANALYTICS,
        dailyHours: [
          { date: "2026-12-22", totalMinutes: 90, hours: 1.5, questionsAttempted: 30, questionsCorrect: 15, accuracyRate: 50.0 },
          { date: "2026-12-23", totalMinutes: 0, hours: 0, questionsAttempted: 0, questionsCorrect: 0, accuracyRate: null },
          { date: "2026-12-24", totalMinutes: 0, hours: 0, questionsAttempted: 0, questionsCorrect: 0, accuracyRate: null },
          { date: "2026-12-25", totalMinutes: 30, hours: 0.5, questionsAttempted: 0, questionsCorrect: 0, accuracyRate: null },
          { date: "2026-12-26", totalMinutes: 0, hours: 0, questionsAttempted: 0, questionsCorrect: 0, accuracyRate: null },
          { date: "2026-12-27", totalMinutes: 0, hours: 0, questionsAttempted: 0, questionsCorrect: 0, accuracyRate: null },
          { date: "2026-12-28", totalMinutes: 90, hours: 1.5, questionsAttempted: 60, questionsCorrect: 50, accuracyRate: 83.33 },
        ],
      },
    });

    const { unmount } = renderAnalyticsRoute();

    const styleGroup = await screen.findByRole("group", { name: /estilo do gráfico/i });
    const barBtn = within(styleGroup).getByRole("button", { name: /^barras$/i });
    const lineBtn = within(styleGroup).getByRole("button", { name: /^linha$/i });
    const areaBtn = within(styleGroup).getByRole("button", { name: /^área$/i });
    const composedBtn = within(styleGroup).getByRole("button", { name: /^combinado$/i });

    expect(barBtn).toHaveAttribute("aria-pressed", "true");
    expect(
      await screen.findByRole("region", { name: /horas líquidas por dia/i }),
    ).toHaveAttribute("data-chart-style", "bar");

    // Alterna para Linha -> atualiza gráfico de horas e gráfico de acerto
    fireEvent.click(lineBtn);
    expect(lineBtn).toHaveAttribute("aria-pressed", "true");
    expect(
      screen.getByRole("region", { name: /horas líquidas por dia/i }),
    ).toHaveAttribute("data-chart-style", "line");
    expect(
      screen.getByRole("region", { name: /evolução da taxa de acerto/i }),
    ).toHaveAttribute("data-chart-style", "line");

    // Alterna para Área
    fireEvent.click(areaBtn);
    expect(areaBtn).toHaveAttribute("aria-pressed", "true");
    expect(
      screen.getByRole("region", { name: /horas líquidas por dia/i }),
    ).toHaveAttribute("data-chart-style", "area");
    expect(
      screen.getByRole("region", { name: /evolução da taxa de acerto/i }),
    ).toHaveAttribute("data-chart-style", "area");

    // Alterna para Combinado -> unifica Horas líquidas + Taxa de acerto em um único gráfico
    fireEvent.click(composedBtn);
    expect(composedBtn).toHaveAttribute("aria-pressed", "true");
    const combinedChart = await screen.findByRole("region", {
      name: /evolução combinada de horas líquidas e acerto/i,
    });
    expect(combinedChart).toHaveAttribute("data-chart-style", "composed");
    expect(
      combinedChart.querySelector(".recharts-wrapper, .recharts-responsive-container"),
    ).not.toBeNull();
    expect(
      screen.queryByRole("region", { name: /evolução da taxa de acerto/i }),
    ).not.toBeInTheDocument();

    // Ao recarregar a página, preserva o estilo selecionado no localStorage
    unmount();
    renderAnalyticsRoute();
    const persistedGroup = await screen.findByRole("group", { name: /estilo do gráfico/i });
    expect(
      within(persistedGroup).getByRole("button", { name: /^combinado$/i }),
    ).toHaveAttribute("aria-pressed", "true");
    expect(
      await screen.findByRole("region", {
        name: /evolução combinada de horas líquidas e acerto/i,
      }),
    ).toBeInTheDocument();
  }, 15000);
});
