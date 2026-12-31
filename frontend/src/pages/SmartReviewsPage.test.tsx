import type { AxiosAdapter, InternalAxiosRequestConfig } from "axios";
import { AxiosError } from "axios";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it } from "vitest";
import App from "@/App";
import { AuthProvider } from "@/auth/AuthContext";
import { apiClient, setStoredAccessToken } from "@/lib/api";

const SAMPLE_USER = {
  id: "11111111-1111-1111-1111-111111111111",
  name: "Maria Concurseira",
  email: "maria@example.com",
  authProvider: "LOCAL" as const,
  planType: "FREE" as const,
  weeklyGoalMinutes: 600,
  currentStreakDays: 5,
  lastStudyDate: "2026-12-28",
  createdAt: "2026-12-26T12:00:00Z",
};

interface MockReviewItem {
  id: string;
  topicId: string;
  topicName: string;
  externalQuestionsUrl: string | null;
  subjectId: string;
  subjectName: string;
  subjectColorHex: string;
  planId: string;
  planName: string;
  accuracyRate: number | null;
  status: "CRITICAL" | "ATTENTION" | "MASTERED";
  lastStudiedAt: string;
  nextReviewDate: string;
  totalQuestionsAttempted: number;
  totalQuestionsCorrect: number;
  dueToday: boolean;
  overdue: boolean;
}

const SAMPLE_ITEMS: MockReviewItem[] = [
  {
    id: "rev-1",
    topicId: "top-crit",
    topicName: "Teoria do Crime",
    externalQuestionsUrl: "https://www.tecconcursos.com.br/s/Q10",
    subjectId: "sub-penal",
    subjectName: "Direito Penal",
    subjectColorHex: "#DC2626",
    planId: "plan-pf",
    planName: "Polícia Federal",
    accuracyRate: 45,
    status: "CRITICAL",
    lastStudiedAt: "2026-12-24T12:00:00Z",
    nextReviewDate: "2026-12-26",
    totalQuestionsAttempted: 20,
    totalQuestionsCorrect: 9,
    dueToday: true,
    overdue: true,
  },
  {
    id: "rev-2",
    topicId: "top-att",
    topicName: "Atos Administrativos",
    externalQuestionsUrl: null,
    subjectId: "sub-adm",
    subjectName: "Direito Administrativo",
    subjectColorHex: "#0EA5E9",
    planId: "plan-pf",
    planName: "Polícia Federal",
    accuracyRate: null,
    status: "ATTENTION",
    lastStudiedAt: "2026-12-21T12:00:00Z",
    nextReviewDate: "2026-12-28",
    totalQuestionsAttempted: 0,
    totalQuestionsCorrect: 0,
    dueToday: true,
    overdue: false,
  },
  {
    id: "rev-3",
    topicId: "top-mast",
    topicName: "Crase",
    externalQuestionsUrl: null,
    subjectId: "sub-port",
    subjectName: "Língua Portuguesa",
    subjectColorHex: "#2563EB",
    planId: "plan-pf",
    planName: "Polícia Federal",
    accuracyRate: 92,
    status: "MASTERED",
    lastStudiedAt: "2026-12-28T10:00:00Z",
    nextReviewDate: "2027-01-27",
    totalQuestionsAttempted: 25,
    totalQuestionsCorrect: 23,
    dueToday: false,
    overdue: false,
  },
];

function createReviewsBackendMock(
  items: MockReviewItem[],
  aiConfig?: {
    planType?: "FREE" | "PRO";
    emailVerified?: boolean;
    aiConfigured?: boolean;
    analysisRemaining?: number;
  },
) {
  const reviewRequests: Array<{ url: string; params: unknown }> = [];
  const manualReviewPosts: Array<Record<string, unknown>> = [];
  const criticalSummaryPosts: string[] = [];
  const liveItems = [...items];
  const planType = aiConfig?.planType ?? "FREE";
  const emailVerified = aiConfig?.emailVerified ?? true;
  const aiConfigured = aiConfig?.aiConfigured ?? true;
  const analysisLimit = planType === "PRO" ? 60 : 3;
  let analysisRemaining = aiConfig?.analysisRemaining ?? analysisLimit;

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
      return reply(200, { ...SAMPLE_USER, planType, emailVerified });
    }

    if (method === "GET" && url === "/api/v1/ai/quota") {
      return reply(200, {
        planType,
        emailVerified,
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

    if (method === "POST" && url === "/api/v1/billing/checkout") {
      return reply(201, {
        sessionId: "cs_test_revisoes",
        checkoutUrl: "https://checkout.stripe.com/c/pay/cs_test_revisoes",
      });
    }

    const criticalSummaryMatch = url.match(/^\/api\/v1\/ai\/critical-topics\/([^/]+)\/summary$/);
    if (method === "POST" && criticalSummaryMatch) {
      const topicId = criticalSummaryMatch[1];
      criticalSummaryPosts.push(topicId);
      analysisRemaining = Math.max(0, analysisRemaining - 1);
      return reply(200, {
        usageLogId: "log-crit-1",
        modelTier: planType === "PRO" ? "STANDARD" : "ECONOMIC",
        modelName: planType === "PRO" ? "gemini-3.8-flash" : "gemini-3.5-flash-lite",
        topicId,
        topicName: "Teoria do Crime",
        subjectName: "Direito Penal",
        accuracyRate: 45,
        totalQuestionsAttempted: 20,
        diagnosis: "Lacuna entre excludentes de ilicitude e culpabilidade.",
        reviewChecklist: [
          "Rever Art. 23 a 25 do CP com exemplos práticos.",
          "Diferenciar erro de tipo do erro de proibição.",
        ],
        memoryTraps: ["Coação física irresistível exclui conduta, não culpabilidade."],
        practiceFocus: "Fazer bateria comentada de 15 questões.",
      });
    }

    if (method === "GET" && url.startsWith("/api/v1/reviews")) {
      reviewRequests.push({ url, params: config.params });
      const dueTodayParam =
        config.params && typeof config.params === "object"
          ? Boolean((config.params as { dueToday?: unknown }).dueToday)
          : url.includes("dueToday=true");

      const scoped = dueTodayParam ? liveItems.filter((item) => item.dueToday) : liveItems;
      return reply(200, {
        counts: {
          critical: scoped.filter((i) => i.status === "CRITICAL").length,
          attention: scoped.filter((i) => i.status === "ATTENTION").length,
          mastered: scoped.filter((i) => i.status === "MASTERED").length,
          dueToday: scoped.filter((i) => i.dueToday).length,
        },
        grouped: {
          CRITICAL: scoped.filter((i) => i.status === "CRITICAL"),
          ATTENTION: scoped.filter((i) => i.status === "ATTENTION"),
          MASTERED: scoped.filter((i) => i.status === "MASTERED"),
        },
        items: scoped,
      });
    }

    if (method === "POST" && url === "/api/v1/reviews") {
      const payload = (typeof config.data === "string" ? JSON.parse(config.data) : config.data) as {
        topicId: string;
        nextReviewDate: string;
        status?: "CRITICAL" | "ATTENTION" | "MASTERED";
      };
      manualReviewPosts.push(payload);
      const nextStatus = payload.status ?? "ATTENTION";
      const todayIso = new Date().toISOString().slice(0, 10);
      const existingIndex = liveItems.findIndex((item) => item.topicId === payload.topicId);
      const nextItem: MockReviewItem = {
        id: existingIndex >= 0 ? liveItems[existingIndex].id : "rev-manual-1",
        topicId: payload.topicId,
        topicName: payload.topicId === "top-crit" ? "Teoria do Crime" : "Inquérito Policial",
        externalQuestionsUrl: null,
        subjectId: "sub-penal",
        subjectName: "Direito Penal",
        subjectColorHex: "#DC2626",
        planId: "plan-pf",
        planName: "Polícia Federal",
        accuracyRate: existingIndex >= 0 ? liveItems[existingIndex].accuracyRate : null,
        status: nextStatus,
        lastStudiedAt: "2026-12-29T18:00:00Z",
        nextReviewDate: payload.nextReviewDate,
        totalQuestionsAttempted: existingIndex >= 0 ? liveItems[existingIndex].totalQuestionsAttempted : 0,
        totalQuestionsCorrect: existingIndex >= 0 ? liveItems[existingIndex].totalQuestionsCorrect : 0,
        dueToday: payload.nextReviewDate <= todayIso,
        overdue: false,
      };
      if (existingIndex >= 0) {
        liveItems[existingIndex] = nextItem;
      } else {
        liveItems.push(nextItem);
      }
      return reply(200, {
        id: nextItem.id,
        topicId: nextItem.topicId,
        accuracyRate: nextItem.accuracyRate,
        status: nextItem.status,
        lastStudiedAt: nextItem.lastStudiedAt,
        nextReviewDate: nextItem.nextReviewDate,
      });
    }

    // Rotas usadas caso usuário clique "Revisar agora" para navegar até /foco?topicId=...
    if (method === "GET" && url === "/api/v1/plans") {
      return reply(200, [
        {
          id: "plan-pf",
          name: "Polícia Federal",
          description: null,
          examDate: null,
          active: true,
          createdAt: "2026-12-26T12:00:00Z",
          updatedAt: "2026-12-26T12:00:00Z",
        },
      ]);
    }
    if (method === "GET" && url === "/api/v1/plans/plan-pf/subjects") {
      return reply(200, [
        {
          id: "sub-penal",
          planId: "plan-pf",
          name: "Direito Penal",
          colorHex: "#DC2626",
          weight: 3,
          cycleOrder: 0,
          createdAt: "2026-12-26T12:00:00Z",
          updatedAt: "2026-12-26T12:00:00Z",
        },
      ]);
    }
    if (method === "GET" && url === "/api/v1/subjects/sub-penal/topics") {
      return reply(200, [
        {
          id: "top-crit",
          subjectId: "sub-penal",
          name: "Teoria do Crime",
          externalQuestionsUrl: "https://www.tecconcursos.com.br/s/Q10",
          completed: false,
          sortOrder: 0,
          createdAt: "2026-12-26T12:00:00Z",
          updatedAt: "2026-12-26T12:00:00Z",
        },
        {
          id: "top-inq",
          subjectId: "sub-penal",
          name: "Inquérito Policial",
          externalQuestionsUrl: null,
          completed: false,
          sortOrder: 1,
          createdAt: "2026-12-26T12:00:00Z",
          updatedAt: "2026-12-26T12:00:00Z",
        },
      ]);
    }

    return reply(404, { detail: `Rota não mapeada: ${method} ${url}` });
  };

  apiClient.defaults.adapter = adapter;
  return { reviewRequests, manualReviewPosts, criticalSummaryPosts };
}

function renderReviewsRoute() {
  setStoredAccessToken("valid-jwt");
  return render(
    <MemoryRouter initialEntries={["/revisoes"]}>
      <AuthProvider googleClientId="test-client-id">
        <App />
      </AuthProvider>
    </MemoryRouter>,
  );
}

describe("Tela Revisões Inteligentes (SES-06)", () => {
  beforeEach(() => {
    localStorage.clear();
  });

  it("exibe abas do semáforo com métricas, filtra ?dueToday=true e abre /foco?topicId= ao clicar em Revisar agora", async () => {
    const backend = createReviewsBackendMock(SAMPLE_ITEMS);
    renderReviewsRoute();

    expect(
      await screen.findByRole("heading", { name: /revisões inteligentes/i }),
    ).toBeInTheDocument();

    // 1. Aba Crítico ativa por padrão exibindo taxa de acerto, total de questões, data sugerida e atraso
    const tablist = await screen.findByRole("tablist", { name: /semáforo de revisões/i });
    const criticalTab = within(tablist).getByRole("tab", { name: /crítico/i });
    const attentionTab = within(tablist).getByRole("tab", { name: /atenção/i });
    const masteredTab = within(tablist).getByRole("tab", { name: /dominado/i });

    expect(criticalTab).toHaveAttribute("aria-selected", "true");
    expect(criticalTab).toHaveTextContent("1");
    expect(attentionTab).toHaveTextContent("1");
    expect(masteredTab).toHaveTextContent("1");

    expect(await screen.findByText("Teoria do Crime")).toBeInTheDocument();
    expect(screen.getByText(/45,0%|45%/)).toBeInTheDocument();
    expect(screen.getByText(/20 questões/i)).toBeInTheDocument();
    expect(screen.getByText(/26\/12\/2026/)).toBeInTheDocument();
    expect(screen.getByText(/atrasada/i)).toBeInTheDocument();

    const reviewNowLink = screen.getByRole("link", { name: /revisar agora/i });
    expect(reviewNowLink).toHaveAttribute("href", "/foco?topicId=top-crit");

    // 2. Navega para Atenção (sessão sem questões) e Dominado (futura)
    fireEvent.click(attentionTab);
    expect(attentionTab).toHaveAttribute("aria-selected", "true");
    expect(await screen.findByText("Atos Administrativos")).toBeInTheDocument();
    expect(screen.getByText(/sem questões/i)).toBeInTheDocument();
    expect(screen.getByText(/^para hoje$/i)).toBeInTheDocument();

    fireEvent.click(masteredTab);
    expect(await screen.findByText("Crase")).toBeInTheDocument();
    expect(screen.getByText(/92,0%|92%/)).toBeInTheDocument();
    expect(screen.getByText(/25 questões/i)).toBeInTheDocument();

    // 3. Filtro "Somente para hoje / vencidas" envia dueToday=true e oculta futuras de Dominado
    const dueTodayToggle = screen.getByRole("checkbox", {
      name: /somente para hoje/i,
    });
    fireEvent.click(dueTodayToggle);

    await waitFor(() => {
      expect(
        backend.reviewRequests.some(
          (req) =>
            req.params &&
            typeof req.params === "object" &&
            (req.params as { dueToday?: boolean }).dueToday === true,
        ),
      ).toBe(true);
    });
    expect(masteredTab).toHaveTextContent("0");
    expect(screen.queryByText("Crase")).not.toBeInTheDocument();

    // 4. Volta para Crítico e clica em "Revisar agora" abrindo /foco?topicId=top-crit
    fireEvent.click(criticalTab);
    fireEvent.click(await screen.findByRole("link", { name: /revisar agora/i }));

    expect(
      await screen.findByRole("heading", { name: /foco \/ cronômetro/i }),
    ).toBeInTheDocument();
    const topicSelect = (await screen.findByLabelText(/tópico de estudo/i)) as HTMLSelectElement;
    await waitFor(() => {
      expect(topicSelect.value).toBe("top-crit");
    });
  }, 15000);

  it("exibe estado vazio amigável quando ainda não há revisões agendadas", async () => {
    createReviewsBackendMock([]);
    renderReviewsRoute();

    expect(
      await screen.findByText(/nenhuma revisão inteligente agendada ainda/i),
    ).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /iniciar sessão no foco/i })).toHaveAttribute(
      "href",
      "/foco",
    );
  });

  it("permite agendar revisão manualmente direto na tela /revisoes sem precisar ir para /foco", async () => {
    const backend = createReviewsBackendMock([]);
    renderReviewsRoute();

    expect(
      await screen.findByText(/nenhuma revisão inteligente agendada ainda/i),
    ).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /\+?\s*agendar revisão/i }));

    const form = await screen.findByRole("form", { name: /agendar revisão manual/i });
    const topicSelect = (await within(form).findByLabelText(/tópico/i)) as HTMLSelectElement;
    await waitFor(() => {
      expect(topicSelect.options.length).toBeGreaterThanOrEqual(2);
    });
    fireEvent.change(topicSelect, { target: { value: "top-inq" } });

    const statusSelect = within(form).getByLabelText(/prioridade|status/i) as HTMLSelectElement;
    fireEvent.change(statusSelect, { target: { value: "CRITICAL" } });

    const dateInput = within(form).getByLabelText(/data da revisão/i) as HTMLInputElement;
    const targetDate = "2099-01-15";
    fireEvent.change(dateInput, { target: { value: targetDate } });

    fireEvent.click(within(form).getByRole("button", { name: /salvar agendamento/i }));

    await waitFor(() => {
      expect(backend.manualReviewPosts).toHaveLength(1);
    });
    expect(backend.manualReviewPosts[0]).toEqual({
      topicId: "top-inq",
      nextReviewDate: targetDate,
      status: "CRITICAL",
    });

    expect(await screen.findByText(/revisão agendada com sucesso/i)).toBeInTheDocument();
    expect(await screen.findByText("Inquérito Policial")).toBeInTheDocument();
  }, 15000);

  it("gera checklist rápido de IA somente para tópicos Críticos e mantém resultado em cache na aba", async () => {
    const backend = createReviewsBackendMock(SAMPLE_ITEMS, {
      planType: "FREE",
      emailVerified: true,
      analysisRemaining: 3,
    });
    renderReviewsRoute();

    expect(await screen.findByText("Teoria do Crime")).toBeInTheDocument();
    expect(screen.getByText(/3 restantes neste mês \(3\/3\)/i)).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /gerar checklist rápido/i }));

    expect(
      await screen.findByText(/lacuna entre excludentes de ilicitude e culpabilidade/i),
    ).toBeInTheDocument();
    expect(screen.getByText(/rever art\. 23 a 25 do cp/i)).toBeInTheDocument();
    expect(screen.getByText(/coação física irresistível exclui conduta/i)).toBeInTheDocument();
    expect(screen.getByText(/2 restantes neste mês \(2\/3\)/i)).toBeInTheDocument();
    expect(backend.criticalSummaryPosts).toEqual(["top-crit"]);

    // Na aba Atenção não deve oferecer checklist de tópico crítico
    const tablist = screen.getByRole("tablist", { name: /semáforo de revisões/i });
    fireEvent.click(within(tablist).getByRole("tab", { name: /atenção/i }));
    expect(await screen.findByText("Atos Administrativos")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /gerar checklist rápido/i })).not.toBeInTheDocument();

    // Ao voltar para Crítico, o checklist gerado continua visível e protegido contra reenvio repetido
    fireEvent.click(within(tablist).getByRole("tab", { name: /crítico/i }));
    expect(
      await screen.findByText(/lacuna entre excludentes de ilicitude e culpabilidade/i),
    ).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /checklist gerado/i })).toBeDisabled();
    expect(backend.criticalSummaryPosts).toHaveLength(1);
  }, 15000);

  it("bloqueia checklist crítico e exibe aviso Pro quando cota mensal de análises do Free zera", async () => {
    createReviewsBackendMock(SAMPLE_ITEMS, {
      planType: "FREE",
      emailVerified: true,
      analysisRemaining: 0,
    });
    renderReviewsRoute();

    expect(await screen.findByText("Teoria do Crime")).toBeInTheDocument();
    expect(screen.getByText(/cota mensal de análises por ia esgotada/i)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /assinar pro/i })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /gerar checklist rápido/i })).toBeDisabled();
  }, 15000);
});
