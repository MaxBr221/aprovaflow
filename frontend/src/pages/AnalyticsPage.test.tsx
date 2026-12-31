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
  range: "WEEK" | "MONTH" | "QUARTER" | "YEAR" | "ALL" | "CUSTOM";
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
  hoursBySubject?: Array<{
    subjectId: string;
    subjectName: string;
    subjectColorHex: string;
    totalDurationSeconds: number;
    totalMinutes: number;
    hours: number;
    percentage: number;
    sessionCount: number;
    questionsAttempted: number;
    questionsCorrect: number;
    accuracyRate: number | null;
  }>;
  hoursByStudyType?: Array<{
    studyType: "THEORY" | "REVIEW" | "QUESTIONS" | "LAW";
    label: string;
    totalDurationSeconds: number;
    totalMinutes: number;
    hours: number;
    percentage: number;
    sessionCount: number;
    questionsAttempted: number;
    questionsCorrect: number;
    accuracyRate: number | null;
  }>;
  durationHistogram?: Array<{
    key: string;
    label: string;
    minMinutes: number;
    maxMinutesExclusive: number | null;
    sessionCount: number;
    totalDurationSeconds: number;
    totalHours: number;
    sessionPercentage: number;
    accuracyRate: number | null;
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
  stackedTimeline?: Array<{
    key: string;
    label: string;
    startDate: string;
    endDate: string;
    totalMinutes: number;
    totalHours: number;
    segments: Array<{
      subjectId: string;
      subjectName: string;
      subjectColorHex: string;
      totalMinutes: number;
      hours: number;
    }>;
  }>;
  hoursByTopic?: Array<{
    topicId: string;
    topicName: string;
    subjectId: string;
    subjectName: string;
    totalDurationSeconds: number;
    totalMinutes: number;
    hours: number;
    percentage: number;
    sessionCount: number;
    questionsAttempted: number;
    questionsCorrect: number;
    accuracyRate: number | null;
  }>;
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
  responses: Partial<
    Record<"week" | "month" | "quarter" | "year" | "all" | "custom", MockAnalyticsPayload>
  >,
  requestedUrls?: string[],
  planType: "FREE" | "PRO" = "PRO",
  mockExamConfig?: {
    plans?: Array<{
      id: string;
      name: string;
      description: string | null;
      examDate: string | null;
      active: boolean;
      createdAt: string;
      updatedAt: string;
    }>;
    initialMockExamsByPlan?: Record<
      string,
      Array<{
        id: string;
        planId: string;
        title: string;
        takenOn: string;
        scoringMode: "CEBRASPE" | "MULTIPLE_CHOICE" | "CUSTOM";
        wrongPenalty: number;
        totalQuestions: number;
        correctAnswers: number;
        wrongAnswers: number;
        blankAnswers: number;
        rawScore: number;
        netScore: number;
        netPercentage: number;
        durationMinutes: number | null;
        notes: string | null;
        createdAt: string;
        updatedAt: string;
      }>
    >;
    ai?: {
      emailVerified?: boolean;
      aiConfigured?: boolean;
      analysisRemaining?: number;
    };
    sessions?: Array<{
      id: string;
      topicId: string;
      topicName: string;
      subjectId: string;
      subjectName: string;
      subjectColorHex: string;
      planId: string;
      planName: string;
      studyType: "THEORY" | "REVIEW" | "QUESTIONS" | "LAW";
      durationSeconds: number;
      questionsAttempted: number;
      questionsCorrect: number;
      startedAt: string;
      finishedAt: string;
      createdAt: string;
    }>;
  },
) {
  const mockPlans = mockExamConfig?.plans ?? [
    {
      id: "plan-default",
      name: "Polícia Federal",
      description: null,
      examDate: null,
      active: true,
      createdAt: "2026-12-26T12:00:00Z",
      updatedAt: "2026-12-26T12:00:00Z",
    },
  ];
  const mockExamsStore = Object.values(mockExamConfig?.initialMockExamsByPlan ?? {}).flat();
  const mockExamPosts: Array<Record<string, unknown>> = [];
  const mockExamPuts: Array<{ id: string; body: Record<string, unknown> }> = [];
  const mockExamDeletes: string[] = [];
  const tacticalPlanRequests: Array<{ range: string }> = [];
  const aiEmailVerified = mockExamConfig?.ai?.emailVerified ?? true;
  const aiConfigured = mockExamConfig?.ai?.aiConfigured ?? true;
  const analysisLimit = planType === "PRO" ? 60 : 3;
  let analysisRemaining = mockExamConfig?.ai?.analysisRemaining ?? analysisLimit;

  function computeServerMockExam(
    id: string,
    payload: {
      planId: string;
      title: string;
      takenOn: string;
      scoringMode: "CEBRASPE" | "MULTIPLE_CHOICE" | "CUSTOM";
      wrongPenalty?: number | null;
      totalQuestions: number;
      correctAnswers: number;
      wrongAnswers: number;
      blankAnswers: number;
      durationMinutes?: number | null;
      notes?: string | null;
    },
  ) {
    const penalty =
      payload.scoringMode === "CEBRASPE"
        ? 1
        : payload.scoringMode === "MULTIPLE_CHOICE"
          ? 0
          : Number(payload.wrongPenalty ?? 0);
    const rawScore = Number(payload.correctAnswers.toFixed(2));
    const netScore = Number((payload.correctAnswers - penalty * payload.wrongAnswers).toFixed(2));
    const netPercentage = Number(((netScore * 100) / payload.totalQuestions).toFixed(2));
    return {
      id,
      planId: payload.planId,
      title: payload.title,
      takenOn: payload.takenOn,
      scoringMode: payload.scoringMode,
      wrongPenalty: penalty,
      totalQuestions: payload.totalQuestions,
      correctAnswers: payload.correctAnswers,
      wrongAnswers: payload.wrongAnswers,
      blankAnswers: payload.blankAnswers,
      rawScore,
      netScore,
      netPercentage,
      durationMinutes: payload.durationMinutes ?? null,
      notes: payload.notes ?? null,
      createdAt: "2026-12-30T12:00:00Z",
      updatedAt: "2026-12-30T12:00:00Z",
    };
  }

  const adapter: AxiosAdapter = async (config: InternalAxiosRequestConfig) => {
    const method = (config.method ?? "get").toUpperCase();
    const url = config.url ?? "";
    const body = typeof config.data === "string" ? JSON.parse(config.data) : config.data;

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
      return reply(200, { ...SAMPLE_USER, planType, emailVerified: aiEmailVerified });
    }

    if (method === "GET" && url === "/api/v1/ai/quota") {
      return reply(200, {
        planType,
        emailVerified: aiEmailVerified,
        aiConfigured,
        usageMonth: "2026-12",
        resetsAt: "2027-01-01T00:00:00Z",
        modelTier: planType === "PRO" ? "STANDARD" : "ECONOMIC",
        modelName: planType === "PRO" ? "gemini-3.8-flash" : "gemini-3.5-flash-lite",
        editalExtraction: {
          used: 0,
          limit: planType === "PRO" ? 20 : 1,
          remaining: planType === "PRO" ? 20 : 1,
        },
        analysis: {
          used: Math.max(0, analysisLimit - analysisRemaining),
          limit: analysisLimit,
          remaining: analysisRemaining,
        },
      });
    }

    if (method === "POST" && url.startsWith("/api/v1/ai/tactical-plan")) {
      const rangeParam =
        typeof config.params?.range === "string" ? config.params.range : "week";
      tacticalPlanRequests.push({ range: rangeParam });
      analysisRemaining = Math.max(0, analysisRemaining - 1);
      return reply(200, {
        usageLogId: "log-tactical-1",
        modelTier: planType === "PRO" ? "STANDARD" : "ECONOMIC",
        modelName: planType === "PRO" ? "gemini-3.8-flash" : "gemini-3.5-flash-lite",
        range: rangeParam.toUpperCase(),
        headline: "Reforce Direito Penal em blocos menores",
        summary: "Direito Penal está com 50% de acerto e exige prioridade na semana.",
        priorities: [
          {
            subjectName: "Direito Penal",
            action: "Revisar Teoria do Crime com baterias de 20 questões",
            reason: "Menor taxa de acerto do ranking (50%)",
            suggestedHoursPercentage: 45,
          },
        ],
        weeklyActions: [
          "Inserir pausa curta a cada 50 minutos contínuos.",
          "Concentrar questões de Penal no início do dia.",
        ],
        fatigueGuidance: "Ative ciclos de 50/10 para evitar queda após 60 min.",
        metricsSnapshot: {
          totalHours: 3.5,
          averageQuestionsPerHour: 25.71,
          criticalTopicsCount: 1,
          dueReviewsCount: 1,
          fatigueLevel: "NORMAL",
          activePlanName: "Polícia Federal",
          daysUntilExam: 30,
          latestMockExamNetPercentage: 72.5,
        },
      });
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

    if (method === "GET" && url === "/api/v1/sessions") {
      return reply(200, mockExamConfig?.sessions ?? []);
    }

    if (method === "GET" && url.startsWith("/api/v1/analytics")) {
      const rangeParam =
        typeof config.params?.range === "string" ? config.params.range : "week";
      const startParam =
        typeof config.params?.startDate === "string" ? `&startDate=${config.params.startDate}` : "";
      const endParam =
        typeof config.params?.endDate === "string" ? `&endDate=${config.params.endDate}` : "";
      const subjectParam =
        typeof config.params?.subjectId === "string" ? `&subjectId=${config.params.subjectId}` : "";
      requestedUrls?.push(`${url}?range=${rangeParam}${startParam}${endParam}${subjectParam}`);
      const payload =
        responses[rangeParam as "week" | "month" | "quarter" | "year" | "all" | "custom"];
      if (!payload) {
        return reply(500, { detail: "Erro ao consultar métricas." });
      }
      return reply(200, payload);
    }

    if (method === "GET" && url === "/api/v1/plans") {
      return reply(200, mockPlans);
    }

    if (method === "GET" && url === "/api/v1/mock-exams") {
      const requestedPlanId =
        typeof config.params?.planId === "string" ? config.params.planId : undefined;
      const targetPlan = requestedPlanId
        ? mockPlans.find((p) => p.id === requestedPlanId)
        : mockPlans.find((p) => p.active) ?? mockPlans[0];
      if (!targetPlan) {
        return reply(200, {
          planId: null,
          planName: null,
          planExamDate: null,
          daysUntilExam: null,
          totalMockExams: 0,
          latestNetScore: null,
          bestNetScore: null,
          averageNetPercentage: null,
          scoreDeltaSinceFirst: null,
          items: [],
        });
      }
      const planItems = mockExamsStore
        .filter((item) => item.planId === targetPlan.id)
        .sort((a, b) => a.takenOn.localeCompare(b.takenOn));
      const daysUntilExam = targetPlan.examDate
        ? Math.round(
            (Date.parse(`${targetPlan.examDate}T00:00:00Z`) -
              Date.parse("2026-12-30T00:00:00Z")) /
              86_400_000,
          )
        : null;
      const latestNetScore = planItems.at(-1)?.netScore ?? null;
      const bestNetScore =
        planItems.length > 0 ? Math.max(...planItems.map((i) => i.netScore)) : null;
      const avgPct =
        planItems.length > 0
          ? Number(
              (
                planItems.reduce((sum, item) => sum + item.netPercentage, 0) /
                planItems.length
              ).toFixed(2),
            )
          : null;
      const delta =
        planItems.length >= 2 && latestNetScore !== null
          ? Number((latestNetScore - planItems[0].netScore).toFixed(2))
          : null;

      return reply(200, {
        planId: targetPlan.id,
        planName: targetPlan.name,
        planExamDate: targetPlan.examDate,
        daysUntilExam,
        totalMockExams: planItems.length,
        latestNetScore,
        bestNetScore,
        averageNetPercentage: avgPct,
        scoreDeltaSinceFirst: delta,
        items: planItems,
      });
    }

    if (method === "POST" && url === "/api/v1/mock-exams") {
      mockExamPosts.push(body as Record<string, unknown>);
      const created = computeServerMockExam(
        `exam-${mockExamsStore.length + 1}`,
        body as Parameters<typeof computeServerMockExam>[1],
      );
      mockExamsStore.push(created);
      return reply(201, created);
    }

    const mockExamIdMatch = url.match(/^\/api\/v1\/mock-exams\/([^/]+)$/);
    if (method === "PUT" && mockExamIdMatch) {
      const targetId = mockExamIdMatch[1];
      mockExamPuts.push({ id: targetId, body: body as Record<string, unknown> });
      const idx = mockExamsStore.findIndex((item) => item.id === targetId);
      if (idx < 0) {
        return reply(404, { detail: "Simulado não encontrado." });
      }
      const updated = computeServerMockExam(
        targetId,
        body as Parameters<typeof computeServerMockExam>[1],
      );
      mockExamsStore[idx] = updated;
      return reply(200, updated);
    }

    if (method === "DELETE" && mockExamIdMatch) {
      const targetId = mockExamIdMatch[1];
      mockExamDeletes.push(targetId);
      const idx = mockExamsStore.findIndex((item) => item.id === targetId);
      if (idx < 0) {
        return reply(404, { detail: "Simulado não encontrado." });
      }
      mockExamsStore.splice(idx, 1);
      return reply(204, undefined);
    }

    return reply(404, { detail: `Rota não mapeada: ${method} ${url}` });
  };

  apiClient.defaults.adapter = adapter;
  return { mockExamPosts, mockExamPuts, mockExamDeletes, tacticalPlanRequests };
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

  it("mantém /desempenho focado em gráficos e simulados sem exibir os cards removidos", async () => {
    installAnalyticsMock({ week: WEEK_ANALYTICS });
    renderAnalyticsRoute();

    expect(
      await screen.findByRole("region", { name: /evolução de simulados/i }),
    ).toBeInTheDocument();
    expect(
      screen.queryByRole("region", { name: /termômetro de fadiga/i }),
    ).not.toBeInTheDocument();
    expect(
      screen.queryByRole("region", { name: /copiloto tático com ia/i }),
    ).not.toBeInTheDocument();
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

  it("exibe evolução de simulados até examDate do edital, valida e executa CRUD completo com critério Cebraspe/Custom em /desempenho", async () => {
    const tracker = installAnalyticsMock({ week: WEEK_ANALYTICS }, undefined, "FREE", {
      plans: [
        {
          id: "plan-pf",
          name: "Polícia Federal",
          description: null,
          examDate: "2027-02-13",
          active: true,
          createdAt: "2026-12-26T12:00:00Z",
          updatedAt: "2026-12-26T12:00:00Z",
        },
        {
          id: "plan-prf",
          name: "PRF",
          description: null,
          examDate: null,
          active: false,
          createdAt: "2026-12-26T12:00:00Z",
          updatedAt: "2026-12-26T12:00:00Z",
        },
      ],
      initialMockExamsByPlan: {
        "plan-pf": [
          {
            id: "exam-1",
            planId: "plan-pf",
            title: "Simulado PF #01",
            takenOn: "2026-12-15",
            scoringMode: "CEBRASPE",
            wrongPenalty: 1.0,
            totalQuestions: 120,
            correctAnswers: 78,
            wrongAnswers: 24,
            blankAnswers: 18,
            rawScore: 78,
            netScore: 54,
            netPercentage: 45,
            durationMinutes: 240,
            notes: "Primeiro simulado",
            createdAt: "2026-12-15T15:00:00Z",
            updatedAt: "2026-12-15T15:00:00Z",
          },
        ],
      },
    });

    renderAnalyticsRoute();

    const mockSection = await screen.findByRole("region", {
      name: /evolução de simulados/i,
    });
    expect(
      await within(mockSection).findByText(/faltam 45 dias para a prova/i),
    ).toBeInTheDocument();
    expect(within(mockSection).getByText("Simulado PF #01")).toBeInTheDocument();
    expect(within(mockSection).getAllByText(/54,00/).length).toBeGreaterThanOrEqual(1);

    const chartRegion = within(mockSection).getByRole("region", {
      name: /gráfico de evolução dos simulados/i,
    });
    expect(chartRegion.querySelector(".recharts-wrapper, .recharts-responsive-container")).not.toBeNull();

    // Abre modal para registrar segundo simulado com penalidade personalizada 0.25
    fireEvent.click(within(mockSection).getByRole("button", { name: /registrar simulado/i }));
    const dialog = await screen.findByRole("dialog", { name: /registrar simulado/i });

    fireEvent.change(within(dialog).getByLabelText(/título do simulado/i), {
      target: { value: "Simulado PF #02" },
    });
    fireEvent.change(within(dialog).getByLabelText(/critério de pontuação/i), {
      target: { value: "CUSTOM" },
    });
    fireEvent.change(within(dialog).getByLabelText(/penalidade por erro/i), {
      target: { value: "0.25" },
    });
    fireEvent.change(within(dialog).getByLabelText(/total de questões/i), {
      target: { value: "100" },
    });
    fireEvent.change(within(dialog).getByLabelText(/^acertos$/i), {
      target: { value: "80" },
    });
    fireEvent.change(within(dialog).getByLabelText(/^erros$/i), {
      target: { value: "12" },
    });
    // Testa validação de campo vazio sem coerção silenciosa para 0
    fireEvent.change(within(dialog).getByLabelText(/em branco/i), {
      target: { value: "" },
    });
    fireEvent.click(within(dialog).getByRole("button", { name: /salvar simulado/i }));
    expect(await within(dialog).findByRole("alert")).toHaveTextContent(
      /inteiros não negativos/i,
    );
    expect(tracker.mockExamPosts).toHaveLength(0);

    // Testa soma inconsistente (5 em branco -> soma 97 != 100)
    fireEvent.change(within(dialog).getByLabelText(/em branco/i), {
      target: { value: "5" },
    });
    fireEvent.click(within(dialog).getByRole("button", { name: /salvar simulado/i }));
    expect(await within(dialog).findByRole("alert")).toHaveTextContent(
      /soma de acertos, erros e em branco deve ser igual ao total/i,
    );
    expect(tracker.mockExamPosts).toHaveLength(0);

    // Testa penalidade personalizada com 4 casas decimais (0.3333) e depois corrige para 0.25
    fireEvent.change(within(dialog).getByLabelText(/penalidade por erro/i), {
      target: { value: "0.3333" },
    });
    fireEvent.change(within(dialog).getByLabelText(/em branco/i), {
      target: { value: "8" },
    });
    expect(within(dialog).getByText(/nota líquida prevista: 76,00/i)).toBeInTheDocument();

    fireEvent.change(within(dialog).getByLabelText(/penalidade por erro/i), {
      target: { value: "0.25" },
    });
    expect(within(dialog).getByText(/nota líquida prevista: 77,00/i)).toBeInTheDocument();
    fireEvent.click(within(dialog).getByRole("button", { name: /salvar simulado/i }));

    await waitFor(() => {
      expect(tracker.mockExamPosts).toHaveLength(1);
    });
    expect(tracker.mockExamPosts[0]).toMatchObject({
      planId: "plan-pf",
      title: "Simulado PF #02",
      scoringMode: "CUSTOM",
      wrongPenalty: 0.25,
      totalQuestions: 100,
      correctAnswers: 80,
      wrongAnswers: 12,
      blankAnswers: 8,
    });
    expect(await within(mockSection).findByText("Simulado PF #02")).toBeInTheDocument();

    // Edita primeiro simulado
    const exam1Row = within(mockSection).getByText("Simulado PF #01").closest("li");
    expect(exam1Row).not.toBeNull();
    fireEvent.click(within(exam1Row as HTMLElement).getByRole("button", { name: /^editar$/i }));
    const editDialog = await screen.findByRole("dialog", { name: /editar simulado/i });
    fireEvent.change(within(editDialog).getByLabelText(/título do simulado/i), {
      target: { value: "Simulado PF #01 Revisado" },
    });
    fireEvent.click(within(editDialog).getByRole("button", { name: /salvar alterações/i }));
    await waitFor(() => {
      expect(tracker.mockExamPuts).toHaveLength(1);
    });
    expect(await within(mockSection).findByText("Simulado PF #01 Revisado")).toBeInTheDocument();

    // Exclui primeiro simulado em 2 cliques
    const updatedRow = within(mockSection).getByText("Simulado PF #01 Revisado").closest("li");
    fireEvent.click(within(updatedRow as HTMLElement).getByRole("button", { name: /^excluir$/i }));
    fireEvent.click(
      within(updatedRow as HTMLElement).getByRole("button", { name: /confirmar exclusão/i }),
    );
    await waitFor(() => {
      expect(tracker.mockExamDeletes).toEqual(["exam-1"]);
    });
    expect(within(mockSection).queryByText("Simulado PF #01 Revisado")).not.toBeInTheDocument();

    // Troca filtro para Edital PRF sem examDate -> exibe estado sem data de prova definida
    fireEvent.change(within(mockSection).getByLabelText(/edital dos simulados/i), {
      target: { value: "plan-prf" },
    });
    expect(
      await within(mockSection).findByText(/sem data de prova definida/i),
    ).toBeInTheDocument();
  }, 15000);

  it("mantém o painel de Simulados disponível mesmo quando /api/v1/analytics falha inicialmente", async () => {
    installAnalyticsMock({}, undefined, "FREE", {
      plans: [
        {
          id: "plan-pf",
          name: "Polícia Federal",
          description: null,
          examDate: null,
          active: true,
          createdAt: "2026-12-26T12:00:00Z",
          updatedAt: "2026-12-26T12:00:00Z",
        },
      ],
    });

    renderAnalyticsRoute();

    expect(await screen.findByRole("alert")).toHaveTextContent(/erro ao consultar métricas/i);
    expect(
      await screen.findByRole("region", { name: /evolução de simulados/i }),
    ).toBeInTheDocument();
  }, 15000);

  it("permite navegar pelas abas Evolução, Tipo de Estudo, Matérias e Histograma escolhendo Pizza, Rosca, Barras, Radar e Histograma com persistência", async () => {
    installAnalyticsMock({
      week: {
        ...WEEK_ANALYTICS,
        hoursBySubject: [
          {
            subjectId: "sub-penal",
            subjectName: "Direito Penal",
            subjectColorHex: "#DC2626",
            totalDurationSeconds: 5400,
            totalMinutes: 90,
            hours: 1.5,
            percentage: 42.86,
            sessionCount: 2,
            questionsAttempted: 30,
            questionsCorrect: 15,
            accuracyRate: 50.0,
          },
          {
            subjectId: "sub-port",
            subjectName: "Português",
            subjectColorHex: "#2563EB",
            totalDurationSeconds: 3600,
            totalMinutes: 60,
            hours: 1.0,
            percentage: 28.57,
            sessionCount: 1,
            questionsAttempted: 40,
            questionsCorrect: 36,
            accuracyRate: 90.0,
          },
          {
            subjectId: "sub-atual",
            subjectName: "Atualidades",
            subjectColorHex: "#F59E0B",
            totalDurationSeconds: 3600,
            totalMinutes: 60,
            hours: 1.0,
            percentage: 28.57,
            sessionCount: 1,
            questionsAttempted: 0,
            questionsCorrect: 0,
            accuracyRate: null,
          },
        ],
        hoursByStudyType: [
          {
            studyType: "QUESTIONS",
            label: "Questões",
            totalDurationSeconds: 5400,
            totalMinutes: 90,
            hours: 1.5,
            percentage: 42.86,
            sessionCount: 2,
            questionsAttempted: 70,
            questionsCorrect: 51,
            accuracyRate: 72.86,
          },
          {
            studyType: "THEORY",
            label: "Teoria",
            totalDurationSeconds: 3600,
            totalMinutes: 60,
            hours: 1.0,
            percentage: 28.57,
            sessionCount: 1,
            questionsAttempted: 0,
            questionsCorrect: 0,
            accuracyRate: null,
          },
          {
            studyType: "REVIEW",
            label: "Revisão",
            totalDurationSeconds: 3600,
            totalMinutes: 60,
            hours: 1.0,
            percentage: 28.57,
            sessionCount: 1,
            questionsAttempted: 20,
            questionsCorrect: 14,
            accuracyRate: 70.0,
          },
          {
            studyType: "LAW",
            label: "Lei Seca",
            totalDurationSeconds: 0,
            totalMinutes: 0,
            hours: 0,
            percentage: 0,
            sessionCount: 0,
            questionsAttempted: 0,
            questionsCorrect: 0,
            accuracyRate: null,
          },
        ],
        durationHistogram: [
          {
            key: "UNDER_25",
            label: "< 25 min",
            minMinutes: 0,
            maxMinutesExclusive: 25,
            sessionCount: 1,
            totalDurationSeconds: 1200,
            totalHours: 0.33,
            sessionPercentage: 25.0,
            accuracyRate: null,
          },
          {
            key: "FROM_25_TO_44",
            label: "25–44 min",
            minMinutes: 25,
            maxMinutesExclusive: 45,
            sessionCount: 2,
            totalDurationSeconds: 4200,
            totalHours: 1.17,
            sessionPercentage: 50.0,
            accuracyRate: 75.0,
          },
          {
            key: "FROM_45_TO_59",
            label: "45–59 min",
            minMinutes: 45,
            maxMinutesExclusive: 60,
            sessionCount: 0,
            totalDurationSeconds: 0,
            totalHours: 0,
            sessionPercentage: 0,
            accuracyRate: null,
          },
          {
            key: "AT_LEAST_60",
            label: "60+ min",
            minMinutes: 60,
            maxMinutesExclusive: null,
            sessionCount: 1,
            totalDurationSeconds: 7200,
            totalHours: 2.0,
            sessionPercentage: 25.0,
            accuracyRate: 60.0,
          },
        ],
      },
    });

    const firstMount = renderAnalyticsRoute();

    const viewTabs = await screen.findByRole("tablist", {
      name: /visualizações de desempenho/i,
    });
    expect(within(viewTabs).getByRole("tab", { name: /^evolução$/i })).toHaveAttribute(
      "aria-selected",
      "true",
    );

    // 1. Aba Tipo de Estudo -> inicia em Pizza, exibe percentuais e alterna para Rosca e Barras horizontais
    fireEvent.click(within(viewTabs).getByRole("tab", { name: /tipo de estudo/i }));
    const studyTypeSection = await screen.findByRole("region", {
      name: /distribuição por tipo de estudo/i,
    });
    expect(studyTypeSection).toHaveAttribute("data-chart-style", "pie");
    expect(within(studyTypeSection).getByText("Questões")).toBeInTheDocument();
    expect(within(studyTypeSection).getByText(/42,9%/)).toBeInTheDocument();
    expect(within(studyTypeSection).getByText("Teoria")).toBeInTheDocument();
    expect(within(studyTypeSection).getByText("Revisão")).toBeInTheDocument();

    const studyTypeStyleGroup = within(studyTypeSection).getByRole("group", {
      name: /estilo do gráfico/i,
    });
    fireEvent.click(within(studyTypeStyleGroup).getByRole("button", { name: /^rosca$/i }));
    expect(studyTypeSection).toHaveAttribute("data-chart-style", "donut");

    fireEvent.click(
      within(studyTypeStyleGroup).getByRole("button", { name: /barras horizontais/i }),
    );
    expect(studyTypeSection).toHaveAttribute("data-chart-style", "horizontalBar");

    // 2. Aba Matérias -> inclui matéria sem questões (Atualidades) e suporta Radar + Pizza
    fireEvent.click(within(viewTabs).getByRole("tab", { name: /^matérias$/i }));
    const subjectsSection = await screen.findByRole("region", {
      name: /distribuição por matéria/i,
    });
    expect(within(subjectsSection).getByText("Atualidades")).toBeInTheDocument();
    expect(within(subjectsSection).getByText(/42,9%/)).toBeInTheDocument();

    const subjectStyleGroup = within(subjectsSection).getByRole("group", {
      name: /estilo do gráfico/i,
    });
    fireEvent.click(within(subjectStyleGroup).getByRole("button", { name: /^radar$/i }));
    expect(subjectsSection).toHaveAttribute("data-chart-style", "radar");
    expect(
      subjectsSection.querySelector(".recharts-wrapper, .recharts-responsive-container"),
    ).not.toBeNull();

    // 3. Aba Histograma -> exibe 4 faixas de duração e alterna para Barras (%) e Linha
    fireEvent.click(within(viewTabs).getByRole("tab", { name: /^histograma$/i }));
    const histogramSection = await screen.findByRole("region", {
      name: /histograma de duração das sessões/i,
    });
    expect(histogramSection).toHaveAttribute("data-chart-style", "histogram");
    expect(within(histogramSection).getByText("< 25 min")).toBeInTheDocument();
    expect(within(histogramSection).getByText("25–44 min")).toBeInTheDocument();
    expect(within(histogramSection).getByText("60+ min")).toBeInTheDocument();
    expect(within(histogramSection).getByText(/50,0%/)).toBeInTheDocument();

    const histogramStyleGroup = within(histogramSection).getByRole("group", {
      name: /estilo do histograma/i,
    });
    fireEvent.click(within(histogramStyleGroup).getByRole("button", { name: /barras \(%\)/i }));
    expect(histogramSection).toHaveAttribute("data-chart-style", "percentageBar");

    fireEvent.click(within(histogramStyleGroup).getByRole("button", { name: /^linha$/i }));
    expect(histogramSection).toHaveAttribute("data-chart-style", "line");

    // 4. Persiste os estilos escolhidos por aba após recarregar
    firstMount.unmount();
    renderAnalyticsRoute();

    const reloadedTabs = await screen.findByRole("tablist", {
      name: /visualizações de desempenho/i,
    });
    fireEvent.click(within(reloadedTabs).getByRole("tab", { name: /tipo de estudo/i }));
    expect(
      await screen.findByRole("region", { name: /distribuição por tipo de estudo/i }),
    ).toHaveAttribute("data-chart-style", "horizontalBar");

    fireEvent.click(within(reloadedTabs).getByRole("tab", { name: /^matérias$/i }));
    expect(
      await screen.findByRole("region", { name: /distribuição por matéria/i }),
    ).toHaveAttribute("data-chart-style", "radar");

    fireEvent.click(within(reloadedTabs).getByRole("tab", { name: /^histograma$/i }));
    expect(
      await screen.findByRole("region", { name: /histograma de duração das sessões/i }),
    ).toHaveAttribute("data-chart-style", "line");
  }, 15000);

  it("exibe Mapa de Constância diário na aba Evolução e permite filtrar matérias pelo nome", async () => {
    installAnalyticsMock({
      week: {
        ...WEEK_ANALYTICS,
        hoursBySubject: [
          {
            subjectId: "sub-penal",
            subjectName: "Direito Penal",
            subjectColorHex: "#DC2626",
            totalDurationSeconds: 5400,
            totalMinutes: 90,
            hours: 1.5,
            percentage: 42.9,
            sessionCount: 2,
            questionsAttempted: 30,
            questionsCorrect: 15,
            accuracyRate: 50.0,
          },
          {
            subjectId: "sub-port",
            subjectName: "Português",
            subjectColorHex: "#2563EB",
            totalDurationSeconds: 3600,
            totalMinutes: 60,
            hours: 1.0,
            percentage: 28.6,
            sessionCount: 1,
            questionsAttempted: 40,
            questionsCorrect: 36,
            accuracyRate: 90.0,
          },
          {
            subjectId: "sub-atual",
            subjectName: "Atualidades",
            subjectColorHex: "#0EA5E9",
            totalDurationSeconds: 3600,
            totalMinutes: 60,
            hours: 1.0,
            percentage: 28.6,
            sessionCount: 1,
            questionsAttempted: 0,
            questionsCorrect: 0,
            accuracyRate: null,
          },
        ],
      },
    });

    renderAnalyticsRoute();

    const heatmap = await screen.findByRole("region", { name: /mapa de constância/i });
    expect(heatmap).toHaveTextContent(/3 de 7 dias ativos/i);

    const viewTabs = screen.getByRole("tablist", {
      name: /visualizações de desempenho/i,
    });
    fireEvent.click(within(viewTabs).getByRole("tab", { name: /^matérias$/i }));

    const subjectsSection = await screen.findByRole("region", {
      name: /distribuição por matéria/i,
    });
    const filterInput = within(subjectsSection).getByLabelText(/filtrar matéria/i);

    fireEvent.change(filterInput, { target: { value: "penal" } });
    expect(within(subjectsSection).getByText("Direito Penal")).toBeInTheDocument();
    expect(within(subjectsSection).queryByText("Português")).not.toBeInTheDocument();
    expect(within(subjectsSection).queryByText("Atualidades")).not.toBeInTheDocument();

    fireEvent.click(within(subjectsSection).getByRole("button", { name: /limpar filtro/i }));
    expect(within(subjectsSection).getByText("Português")).toBeInTheDocument();
    expect(within(subjectsSection).getByText("Atualidades")).toBeInTheDocument();
  }, 15000);

  it("permite configurar nota de corte alvo em Simulados com comparativo e persistência", async () => {
    installAnalyticsMock({ week: WEEK_ANALYTICS }, undefined, "FREE", {
      plans: [
        {
          id: "plan-pf",
          name: "Polícia Federal",
          description: null,
          examDate: "2027-02-13",
          active: true,
          createdAt: "2026-12-26T12:00:00Z",
          updatedAt: "2026-12-26T12:00:00Z",
        },
      ],
      initialMockExamsByPlan: {
        "plan-pf": [
          {
            id: "exam-1",
            planId: "plan-pf",
            title: "Simulado PF #01",
            takenOn: "2026-12-15",
            scoringMode: "CEBRASPE",
            wrongPenalty: 1.0,
            totalQuestions: 120,
            correctAnswers: 78,
            wrongAnswers: 24,
            blankAnswers: 18,
            rawScore: 78,
            netScore: 54,
            netPercentage: 45,
            durationMinutes: 240,
            notes: "Primeiro simulado",
            createdAt: "2026-12-15T15:00:00Z",
            updatedAt: "2026-12-15T15:00:00Z",
          },
        ],
      },
    });

    const firstMount = renderAnalyticsRoute();

    const mockSection = await screen.findByRole("region", {
      name: /evolução de simulados/i,
    });
    const targetInput = await within(mockSection).findByLabelText(/nota de corte/i);

    fireEvent.change(targetInput, { target: { value: "70" } });
    expect(within(mockSection).getByText(/faltam 16,00 pts para o corte/i)).toBeInTheDocument();

    fireEvent.change(targetInput, { target: { value: "50" } });
    expect(within(mockSection).getByText(/acima da nota de corte \(\+4,00\)/i)).toBeInTheDocument();

    firstMount.unmount();
    renderAnalyticsRoute();

    const reloadedMockSection = await screen.findByRole("region", {
      name: /evolução de simulados/i,
    });
    expect(await within(reloadedMockSection).findByLabelText(/nota de corte/i)).toHaveValue(50);
    expect(
      within(reloadedMockSection).getByText(/acima da nota de corte \(\+4,00\)/i),
    ).toBeInTheDocument();
  }, 15000);

  it("permite Total, Customizar e navegação de período para Pro, exibe Linha do Tempo empilhada, Tópicos com Pareto e exporta CSV", async () => {
    const calls: string[] = [];
    const baseHoursBySubject = [
      {
        subjectId: "sub-penal",
        subjectName: "Direito Penal",
        subjectColorHex: "#DC2626",
        totalDurationSeconds: 5400,
        totalMinutes: 90,
        hours: 1.5,
        percentage: 60.0,
        sessionCount: 2,
        questionsAttempted: 30,
        questionsCorrect: 15,
        accuracyRate: 50.0,
      },
      {
        subjectId: "sub-port",
        subjectName: "Português",
        subjectColorHex: "#2563EB",
        totalDurationSeconds: 3600,
        totalMinutes: 60,
        hours: 1.0,
        percentage: 40.0,
        sessionCount: 1,
        questionsAttempted: 40,
        questionsCorrect: 36,
        accuracyRate: 90.0,
      },
    ];
    const topicRows = [
      {
        topicId: "top-crime",
        topicName: "Teoria do Crime",
        subjectId: "sub-penal",
        subjectName: "Direito Penal",
        totalDurationSeconds: 5400,
        totalMinutes: 90,
        hours: 1.5,
        percentage: 60.0,
        sessionCount: 2,
        questionsAttempted: 30,
        questionsCorrect: 15,
        accuracyRate: 50.0,
      },
      {
        topicId: "top-crase",
        topicName: "Crase",
        subjectId: "sub-port",
        subjectName: "Português",
        totalDurationSeconds: 3600,
        totalMinutes: 60,
        hours: 1.0,
        percentage: 40.0,
        sessionCount: 1,
        questionsAttempted: 40,
        questionsCorrect: 36,
        accuracyRate: 90.0,
      },
    ];
    const stackedTimeline = [
      {
        key: "2026-12-22",
        label: "22/12",
        startDate: "2026-12-22",
        endDate: "2026-12-22",
        totalMinutes: 90,
        totalHours: 1.5,
        segments: [
          {
            subjectId: "sub-penal",
            subjectName: "Direito Penal",
            subjectColorHex: "#DC2626",
            totalMinutes: 90,
            hours: 1.5,
          },
        ],
      },
      {
        key: "2026-12-28",
        label: "28/12",
        startDate: "2026-12-28",
        endDate: "2026-12-28",
        totalMinutes: 60,
        totalHours: 1.0,
        segments: [
          {
            subjectId: "sub-port",
            subjectName: "Português",
            subjectColorHex: "#2563EB",
            totalMinutes: 60,
            hours: 1.0,
          },
        ],
      },
    ];

    installAnalyticsMock(
      {
        week: {
          ...WEEK_ANALYTICS,
          hoursBySubject: baseHoursBySubject,
          hoursByTopic: topicRows,
          stackedTimeline,
        },
        all: {
          ...MONTH_ANALYTICS,
          range: "ALL",
          startDate: "2026-10-01",
          endDate: "2026-12-28",
          hoursBySubject: baseHoursBySubject,
          hoursByTopic: topicRows,
          stackedTimeline,
        },
        custom: {
          ...MONTH_ANALYTICS,
          range: "CUSTOM",
          startDate: "2026-12-01",
          endDate: "2026-12-20",
          hoursBySubject: baseHoursBySubject,
          hoursByTopic: topicRows,
          stackedTimeline,
        },
      },
      calls,
      "PRO",
      {
        sessions: [
          {
            id: "ses-1",
            topicId: "top-crime",
            topicName: "Teoria do Crime",
            subjectId: "sub-penal",
            subjectName: "Direito Penal",
            subjectColorHex: "#DC2626",
            planId: "plan-default",
            planName: "Polícia Federal",
            studyType: "QUESTIONS",
            durationSeconds: 5400,
            questionsAttempted: 30,
            questionsCorrect: 15,
            startedAt: "2026-12-22T12:00:00Z",
            finishedAt: "2026-12-22T13:30:00Z",
            createdAt: "2026-12-22T13:30:00Z",
          },
        ],
      },
    );

    const createObjectUrlSpy = vi.fn(() => "blob:aprovaflow-csv");
    const revokeObjectUrlSpy = vi.fn();
    Object.defineProperty(URL, "createObjectURL", { writable: true, value: createObjectUrlSpy });
    Object.defineProperty(URL, "revokeObjectURL", { writable: true, value: revokeObjectUrlSpy });

    renderAnalyticsRoute();

    const rangeGroup = await screen.findByRole("group", { name: /filtro de período/i });
    fireEvent.click(within(rangeGroup).getByRole("button", { name: /^total$/i }));
    await waitFor(() => {
      expect(calls).toContain("/api/v1/analytics?range=all");
    });

    fireEvent.click(within(rangeGroup).getByRole("button", { name: /^customizar$/i }));
    fireEvent.change(screen.getByLabelText(/início do período/i), {
      target: { value: "2026-12-01" },
    });
    fireEvent.change(screen.getByLabelText(/final do período/i), {
      target: { value: "2026-12-20" },
    });
    fireEvent.click(screen.getByRole("button", { name: /aplicar período/i }));
    await waitFor(() => {
      expect(calls).toContain("/api/v1/analytics?range=custom&startDate=2026-12-01&endDate=2026-12-20");
    });

    // Aba Linha do Tempo empilhada por matéria
    const viewTabs = screen.getByRole("tablist", { name: /visualizações de desempenho/i });
    fireEvent.click(within(viewTabs).getByRole("tab", { name: /linha do tempo/i }));
    const timelineSection = await screen.findByRole("region", {
      name: /linha do tempo por matéria/i,
    });
    expect(
      timelineSection.querySelector(".recharts-wrapper, .recharts-responsive-container"),
    ).not.toBeNull();

    // Aba Matérias -> Drill-down para Tópicos + Matriz Pareto
    fireEvent.click(within(viewTabs).getByRole("tab", { name: /^matérias$/i }));
    const subjectsSection = await screen.findByRole("region", {
      name: /distribuição por matéria/i,
    });
    fireEvent.click(within(subjectsSection).getByRole("button", { name: /^tópicos$/i }));
    expect(within(subjectsSection).getByText("Teoria do Crime")).toBeInTheDocument();
    expect(within(subjectsSection).getByText(/prioridade alta/i)).toBeInTheDocument();
    fireEvent.change(within(subjectsSection).getByLabelText(/filtrar por matéria/i), {
      target: { value: "sub-penal" },
    });
    expect(within(subjectsSection).queryByText("Crase")).not.toBeInTheDocument();

    // Exportar CSV
    fireEvent.click(screen.getByRole("button", { name: /exportar csv/i }));
    await waitFor(() => {
      expect(createObjectUrlSpy).toHaveBeenCalledTimes(1);
    });
  }, 15000);

  it("exibe aba Calendário mensal interativo, modal de Card Compartilhável e Detector de Chute Cebraspe", async () => {
    installAnalyticsMock(
      { week: WEEK_ANALYTICS },
      undefined,
      "FREE",
      {
        plans: [
          {
            id: "plan-pf",
            name: "Polícia Federal",
            description: null,
            examDate: "2027-02-13",
            active: true,
            createdAt: "2026-12-26T12:00:00Z",
            updatedAt: "2026-12-26T12:00:00Z",
          },
        ],
        initialMockExamsByPlan: {
          "plan-pf": [
            {
              id: "exam-1",
              planId: "plan-pf",
              title: "Simulado PF #01",
              takenOn: "2026-12-15",
              scoringMode: "CEBRASPE",
              wrongPenalty: 1.0,
              totalQuestions: 120,
              correctAnswers: 78,
              wrongAnswers: 24,
              blankAnswers: 18,
              rawScore: 78,
              netScore: 54,
              netPercentage: 45,
              durationMinutes: 240,
              notes: null,
              createdAt: "2026-12-15T15:00:00Z",
              updatedAt: "2026-12-15T15:00:00Z",
            },
          ],
        },
        sessions: [
          {
            id: "ses-cal-1",
            topicId: "top-crase",
            topicName: "Uso da Crase",
            subjectId: "sub-port",
            subjectName: "Português",
            subjectColorHex: "#2563EB",
            planId: "plan-pf",
            planName: "Polícia Federal",
            studyType: "QUESTIONS",
            durationSeconds: 3600,
            questionsAttempted: 20,
            questionsCorrect: 18,
            startedAt: "2026-12-28T13:00:00Z",
            finishedAt: "2026-12-28T14:00:00Z",
            createdAt: "2026-12-28T14:00:00Z",
          },
        ],
      },
    );

    renderAnalyticsRoute();

    // 1. Detector de Chute Cebraspe no painel de Simulados
    const mockSection = await screen.findByRole("region", {
      name: /evolução de simulados/i,
    });
    expect(
      await within(mockSection).findByText(/detector de chute/i),
    ).toBeInTheDocument();
    expect(
      within(mockSection).getByText(/24 erros descontaram -24,00 pts/i),
    ).toBeInTheDocument();

    // 2. Modal de Card Compartilhável da Semana
    fireEvent.click(screen.getByRole("button", { name: /compartilhar resumo/i }));
    const shareDialog = await screen.findByRole("dialog", {
      name: /compartilhar resumo da semana/i,
    });
    expect(within(shareDialog).getByText(/3,5 h/i)).toBeInTheDocument();
    expect(within(shareDialog).getByText(/4 dias seguidos/i)).toBeInTheDocument();
    fireEvent.click(within(shareDialog).getByRole("button", { name: /fechar resumo/i }));

    // 3. Aba Calendário Mensal interativo
    const viewTabs = screen.getByRole("tablist", { name: /visualizações de desempenho/i });
    fireEvent.click(within(viewTabs).getByRole("tab", { name: /calendário/i }));

    const calendarSection = await screen.findByRole("region", {
      name: /calendário mensal de estudos/i,
    });
    const dayButton = await within(calendarSection).findByRole("button", {
      name: /28\/12.*1h/i,
    });
    fireEvent.click(dayButton);

    expect(await within(calendarSection).findByText("Uso da Crase")).toBeInTheDocument();
  }, 15000);
});
