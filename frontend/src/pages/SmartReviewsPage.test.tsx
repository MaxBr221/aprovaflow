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

interface MockErrorNote {
  id: string;
  topicId: string;
  topicName: string | null;
  subjectId: string | null;
  subjectName: string | null;
  subjectColorHex: string | null;
  summary: string;
  details: string | null;
  questionUrl: string | null;
  resolved: boolean;
  resolvedAt: string | null;
  createdAt: string;
  updatedAt: string;
  cardType?: "BASIC" | "CLOZE";
  answer?: string | null;
  easeFactor?: number;
  intervalDays?: number;
  repetitions?: number;
  lapses?: number;
  nextReviewDate?: string | null;
  lastReviewedAt?: string | null;
  dueToday?: boolean;
}

function createReviewsBackendMock(
  items: MockReviewItem[],
  aiConfig?: {
    planType?: "FREE" | "PRO";
    emailVerified?: boolean;
    aiConfigured?: boolean;
    analysisRemaining?: number;
    initialErrorNotes?: MockErrorNote[];
  },
) {
  const reviewRequests: Array<{ url: string; params: unknown }> = [];
  const manualReviewPosts: Array<Record<string, unknown>> = [];
  const criticalSummaryPosts: string[] = [];
  const flashcardReviews: Array<{ noteId: string; rating: string }> = [];
  const flashcardGeneratePayloads: Array<Record<string, unknown>> = [];
  const miniMockExamPayloads: Array<Record<string, unknown>> = [];
  const liveItems = [...items];
  const errorNotesStore: MockErrorNote[] = (aiConfig?.initialErrorNotes ?? []).map((note) => ({
    cardType: "BASIC" as const,
    answer: null,
    easeFactor: 2.5,
    intervalDays: 0,
    repetitions: 0,
    lapses: 0,
    nextReviewDate: "2026-12-31",
    lastReviewedAt: null,
    dueToday: !note.resolved,
    ...note,
  }));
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

    if (method === "POST" && url === "/api/v1/ai/flashcards/generate") {
      const reqBody =
        typeof config.data === "string"
          ? (JSON.parse(config.data) as Record<string, unknown>)
          : ((config.data ?? {}) as Record<string, unknown>);
      flashcardGeneratePayloads.push(reqBody);
      analysisRemaining = Math.max(0, analysisRemaining - 1);
      return reply(200, {
        usageLogId: "log-fc-1",
        modelTier: planType === "PRO" ? "STANDARD" : "ECONOMIC",
        modelName: planType === "PRO" ? "gemini-3.8-flash" : "gemini-3.5-flash-lite",
        cards: [
          {
            summary: "Qual o prazo decadencial para impetrar mandado de segurança?",
            answer: "120 dias",
            details: "Lei 12.016/2009, art. 23.",
            cardType: "BASIC",
          },
          {
            summary: "A competência para julgar MS contra Ministro de Estado é do {{STJ}}.",
            answer: "STJ",
            details: "CF, art. 105, I, b.",
            cardType: planType === "PRO" ? "CLOZE" : "BASIC",
          },
        ],
      });
    }

    if (method === "POST" && url === "/api/v1/ai/mini-mock-exam/generate") {
      const reqBody =
        typeof config.data === "string"
          ? (JSON.parse(config.data) as Record<string, unknown>)
          : ((config.data ?? {}) as Record<string, unknown>);
      miniMockExamPayloads.push(reqBody);
      analysisRemaining = Math.max(0, analysisRemaining - 1);
      return reply(200, {
        usageLogId: "log-sim-1",
        modelTier: "STANDARD",
        modelName: "gemini-3.8-flash",
        boardStyle: reqBody.boardStyle ?? "CEBRASPE",
        questions: [
          {
            topicId: "top-crase",
            topicName: "Crase e Regência",
            subjectName: "Língua Portuguesa",
            statement:
              "Julgue: diante de pronome possessivo feminino singular, o emprego da crase é obrigatório.",
            options: ["Certo", "Errado"],
            correctOptionIndex: 1,
            explanation: "Errado. O emprego da crase diante de possessivo feminino singular é facultativo.",
            trapHighlight: "Possessivo feminino singular = crase facultativa.",
          },
          {
            topicId: "top-dir",
            topicName: "Atos Administrativos",
            subjectName: "Direito Administrativo",
            statement: "Julgue: a revogação de ato administrativo válido produz efeitos ex nunc.",
            options: ["Certo", "Errado"],
            correctOptionIndex: 0,
            explanation: "Certo. A revogação não retroage e respeita direitos adquiridos.",
            trapHighlight: "Revogação = ex nunc.",
          },
        ],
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

    if (method === "GET" && url === "/api/v1/error-notes") {
      const maxNotes = planType === "PRO" ? null : 10;
      const pendingCount = errorNotesStore.filter((n) => !n.resolved).length;
      const dueCount = errorNotesStore.filter((n) => !n.resolved && n.dueToday !== false).length;
      return reply(200, {
        items: errorNotesStore,
        totalCount: errorNotesStore.length,
        pendingCount,
        dueCount,
        maxNotes,
        canCreateMore: maxNotes === null || errorNotesStore.length < maxNotes,
      });
    }

    const topicNotesMatch = url.match(/^\/api\/v1\/topics\/([^/]+)\/error-notes$/);
    if (topicNotesMatch) {
      const topicId = topicNotesMatch[1];
      if (method === "GET") {
        return reply(200, errorNotesStore.filter((n) => n.topicId === topicId));
      }
      if (method === "POST") {
        if (planType === "FREE" && errorNotesStore.length >= 10) {
          throw new AxiosError("Limite Free", "ERR_BAD_REQUEST", config, null, {
            data: {
              detail:
                "O plano Free permite até 10 anotações no Caderno de Erros. Faça upgrade para o plano Pro para registrar anotações ilimitadas.",
            },
            status: 422,
            statusText: "Unprocessable Entity",
            headers: {},
            config,
          });
        }
        const payload = (typeof config.data === "string" ? JSON.parse(config.data) : config.data) as {
          summary: string;
          details?: string | null;
          questionUrl?: string | null;
          cardType?: "BASIC" | "CLOZE";
          answer?: string | null;
        };
        if (payload.cardType === "CLOZE" && planType === "FREE") {
          throw new AxiosError("Pro Cloze", "ERR_BAD_REQUEST", config, null, {
            data: { detail: "Flashcards com Lacuna (Cloze) são exclusivos do plano Pro." },
            status: 422,
            statusText: "Unprocessable Entity",
            headers: {},
            config,
          });
        }
        const created: MockErrorNote = {
          id: `err-rev-${errorNotesStore.length + 1}`,
          topicId,
          topicName: topicId === "top-crit" ? "Teoria do Crime" : "Atos Administrativos",
          subjectId: topicId === "top-crit" ? "sub-penal" : "sub-adm",
          subjectName: topicId === "top-crit" ? "Direito Penal" : "Direito Administrativo",
          subjectColorHex: "#DC2626",
          summary: payload.summary,
          details: payload.details ?? null,
          questionUrl: payload.questionUrl ?? null,
          resolved: false,
          resolvedAt: null,
          createdAt: "2026-12-31T14:00:00Z",
          updatedAt: "2026-12-31T14:00:00Z",
          cardType: payload.cardType ?? "BASIC",
          answer: payload.answer ?? null,
          easeFactor: 2.5,
          intervalDays: 0,
          repetitions: 0,
          lapses: 0,
          nextReviewDate: "2026-12-31",
          lastReviewedAt: null,
          dueToday: true,
        };
        errorNotesStore.unshift(created);
        return reply(201, created);
      }
    }

    const noteReviewMatch = url.match(/^\/api\/v1\/error-notes\/([^/]+)\/review$/);
    if (method === "POST" && noteReviewMatch) {
      const noteId = noteReviewMatch[1];
      const payload = (typeof config.data === "string" ? JSON.parse(config.data) : config.data) as {
        rating: "AGAIN" | "HARD" | "GOOD" | "EASY" | "DONE";
      };
      flashcardReviews.push({ noteId, rating: payload.rating });
      const idx = errorNotesStore.findIndex((n) => n.id === noteId);
      if (idx >= 0) {
        const current = errorNotesStore[idx];
        const isDone = payload.rating === "DONE";
        const nextInterval =
          payload.rating === "AGAIN"
            ? 0
            : payload.rating === "HARD"
              ? 1
              : payload.rating === "EASY"
                ? 4
                : (current.repetitions ?? 0) === 0
                  ? 1
                  : 6;
        errorNotesStore[idx] = {
          ...current,
          resolved: isDone,
          resolvedAt: isDone ? "2026-12-31T14:30:00Z" : null,
          repetitions: payload.rating === "AGAIN" ? 0 : (current.repetitions ?? 0) + 1,
          lapses: payload.rating === "AGAIN" ? (current.lapses ?? 0) + 1 : (current.lapses ?? 0),
          intervalDays: nextInterval,
          nextReviewDate: payload.rating === "AGAIN" || isDone ? "2026-12-31" : "2027-01-01",
          lastReviewedAt: "2026-12-31T14:30:00Z",
          dueToday: payload.rating === "AGAIN",
        };
        return reply(200, errorNotesStore[idx]);
      }
    }

    const noteToggleMatch = url.match(/^\/api\/v1\/error-notes\/([^/]+)\/toggle-resolved$/);
    if (method === "PATCH" && noteToggleMatch) {
      const noteId = noteToggleMatch[1];
      const idx = errorNotesStore.findIndex((n) => n.id === noteId);
      if (idx >= 0) {
        const nextResolved = !errorNotesStore[idx].resolved;
        errorNotesStore[idx] = {
          ...errorNotesStore[idx],
          resolved: nextResolved,
          dueToday: !nextResolved,
          resolvedAt: nextResolved ? "2026-12-31T14:10:00Z" : null,
        };
        return reply(200, errorNotesStore[idx]);
      }
    }

    const noteDeleteMatch = url.match(/^\/api\/v1\/error-notes\/([^/]+)$/);
    if (method === "DELETE" && noteDeleteMatch) {
      const noteId = noteDeleteMatch[1];
      const idx = errorNotesStore.findIndex((n) => n.id === noteId);
      if (idx >= 0) {
        errorNotesStore.splice(idx, 1);
      }
      return reply(204, null);
    }

    return reply(404, { detail: `Rota não mapeada: ${method} ${url}` });
  };

  apiClient.defaults.adapter = adapter;
  return {
    reviewRequests,
    manualReviewPosts,
    criticalSummaryPosts,
    errorNotesStore,
    flashcardReviews,
    flashcardGeneratePayloads,
    miniMockExamPayloads,
  };
}

function renderReviewsRoute(initialEntry = "/revisoes") {
  setStoredAccessToken("valid-jwt");
  return render(
    <MemoryRouter initialEntries={[initialEntry]}>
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

  it("exibe e resolve anotações do Caderno de Erros nas revisões e alerta no limite 10/10 do Free", async () => {
    const initialErrorNotes: MockErrorNote[] = [
      {
        id: "err-crit-1",
        topicId: "top-crit",
        topicName: "Teoria do Crime",
        subjectId: "sub-penal",
        subjectName: "Direito Penal",
        subjectColorHex: "#DC2626",
        summary: "Pegadinha sobre coação física irresistível",
        details: "Exclui a conduta (tipicidade), diferente da moral irresistível.",
        questionUrl: null,
        resolved: false,
        resolvedAt: null,
        createdAt: "2026-12-30T10:00:00Z",
        updatedAt: "2026-12-30T10:00:00Z",
      },
      ...Array.from({ length: 9 }, (_, i) => ({
        id: `err-other-${i}`,
        topicId: "top-att",
        topicName: "Atos Administrativos",
        subjectId: "sub-adm",
        subjectName: "Direito Administrativo",
        subjectColorHex: "#0EA5E9",
        summary: `Erro antigo ${i + 1}`,
        details: null,
        questionUrl: null,
        resolved: true,
        resolvedAt: "2026-12-29T10:00:00Z",
        createdAt: "2026-12-28T10:00:00Z",
        updatedAt: "2026-12-29T10:00:00Z",
      })),
    ];

    createReviewsBackendMock(SAMPLE_ITEMS, {
      planType: "FREE",
      emailVerified: true,
      initialErrorNotes,
    });

    renderReviewsRoute();

    const toggleBtn = await screen.findByRole("button", {
      name: /caderno de erros.*1/i,
    });
    fireEvent.click(toggleBtn);

    expect(
      await screen.findByText(/pegadinha sobre coação física irresistível/i),
    ).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /marcar revisado/i }));

    await waitFor(() => {
      expect(screen.getByRole("button", { name: /^reabrir$/i })).toBeInTheDocument();
    });

    // Como já atingiu 10/10 no Free, exibe aviso de limite e link para /planos
    expect(screen.getByText(/10\/10 anotações do plano free utilizadas/i)).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /ver plano pro/i })).toHaveAttribute(
      "href",
      "/planos",
    );
  }, 15000);

  it("treina flashcards com Errei e Acertei (sair da fila), oculta Lacuna, re-enfileira Errei e cria novo flashcard no modal", async () => {
    const initialErrorNotes: MockErrorNote[] = [
      {
        id: "err-fc-1",
        topicId: "top-crit",
        topicName: "Teoria do Crime",
        subjectId: "sub-penal",
        subjectName: "Direito Penal",
        subjectColorHex: "#DC2626",
        summary: "Coação física irresistível exclui a tipicidade?",
        details: "Exclui a conduta e afasta o tipo penal.",
        answer: "Sim (exclui a conduta)",
        cardType: "BASIC",
        questionUrl: null,
        resolved: false,
        resolvedAt: null,
        createdAt: "2026-12-30T10:00:00Z",
        updatedAt: "2026-12-30T10:00:00Z",
        dueToday: true,
      },
      {
        id: "err-fc-2",
        topicId: "top-att",
        topicName: "Atos Administrativos",
        subjectId: "sub-adm",
        subjectName: "Direito Administrativo",
        subjectColorHex: "#0EA5E9",
        summary: "O prazo do mandado de segurança é de {{120 dias}}.",
        details: "Lei 12.016/2009, art. 23.",
        answer: "120 dias",
        cardType: "CLOZE",
        questionUrl: null,
        resolved: false,
        resolvedAt: null,
        createdAt: "2026-12-30T11:00:00Z",
        updatedAt: "2026-12-30T11:00:00Z",
        dueToday: true,
      },
    ];

    const mock = createReviewsBackendMock(SAMPLE_ITEMS, {
      planType: "PRO",
      emailVerified: true,
      initialErrorNotes,
    });

    renderReviewsRoute();

    const flashcardsButton = await screen.findByRole("button", {
      name: /treinar em flashcards \(2\)/i,
    });
    fireEvent.click(flashcardsButton);

    const dialog = await screen.findByRole("dialog", {
      name: /flashcards anki/i,
    });
    expect(within(dialog).getByText("1 / 2")).toBeInTheDocument();
    expect(within(dialog).getByText(/coação física irresistível exclui a tipicidade/i)).toBeInTheDocument();
    expect(within(dialog).queryByText(/exclui a conduta e afasta o tipo penal/i)).not.toBeInTheDocument();

    fireEvent.click(within(dialog).getByRole("button", { name: /virar cartão/i }));
    expect(within(dialog).getByText(/sim \(exclui a conduta\)/i)).toBeInTheDocument();
    expect(within(dialog).getByText(/exclui a conduta e afasta o tipo penal\./i)).toBeInTheDocument();

    // Avalia cartão 1 como ERREI -> volta ao final da fila na mesma sessão!
    fireEvent.click(within(dialog).getByRole("button", { name: /errei/i }));

    await waitFor(() => {
      expect(mock.flashcardReviews).toContainEqual({ noteId: "err-fc-1", rating: "AGAIN" });
    });

    // Agora cartão 2 (Lacuna / Cloze) oculta "120 dias" com "[ ... ]" antes de virar
    expect(await within(dialog).findByText("2 / 3")).toBeInTheDocument();
    expect(within(dialog).getByText(/\[ \.\.\. \]/)).toBeInTheDocument();
    expect(within(dialog).queryByText(/lei 12\.016\/2009/i)).not.toBeInTheDocument();

    fireEvent.click(within(dialog).getByRole("button", { name: /virar cartão/i }));
    expect(within(dialog).getByText(/lei 12\.016\/2009, art\. 23\./i)).toBeInTheDocument();

    fireEvent.click(within(dialog).getByRole("button", { name: /acertei/i }));
    await waitFor(() => {
      expect(mock.flashcardReviews).toContainEqual({ noteId: "err-fc-2", rating: "DONE" });
    });
    expect(mock.errorNotesStore.find((item) => item.id === "err-fc-2")?.resolved).toBe(true);

    // Cartão 1 re-enfileirado aparece como 3 / 3 -> avalia como Acertei e sai da fila
    expect(await within(dialog).findByText("3 / 3")).toBeInTheDocument();
    fireEvent.click(within(dialog).getByRole("button", { name: /virar cartão/i }));
    fireEvent.click(within(dialog).getByRole("button", { name: /acertei/i }));
    await waitFor(() => {
      expect(mock.errorNotesStore.find((item) => item.id === "err-fc-1")?.resolved).toBe(true);
    });

    expect(await within(dialog).findByText(/treino concluído/i)).toBeInTheDocument();

    // Cria um novo flashcard diretamente pelo botão "Novo flashcard" dentro do modal
    fireEvent.click(within(dialog).getByRole("button", { name: /^novo flashcard$/i }));
    fireEvent.change(within(dialog).getByLabelText(/pergunta ou resumo do erro/i), {
      target: { value: "Legítima defesa exige agressão injusta e atual?" },
    });
    fireEvent.change(within(dialog).getByLabelText(/detalhes do erro/i), {
      target: { value: "CP art. 25 — ou iminente." },
    });
    fireEvent.click(within(dialog).getByRole("button", { name: /salvar flashcard/i }));

    await waitFor(() => {
      expect(mock.errorNotesStore.some((item) => item.summary.includes("Legítima defesa"))).toBe(
        true,
      );
    });
    expect(
      await within(dialog).findByText(/legítima defesa exige agressão injusta e atual\?/i),
    ).toBeInTheDocument();

    fireEvent.click(within(dialog).getByRole("button", { name: /^fechar$/i }));
    expect(
      await screen.findByRole("button", { name: /treinar em flashcards \(1\)/i }),
    ).toBeInTheDocument();
  }, 15000);

  it("expande campos extras sob demanda (+ Gabarito, Link e Lacuna) mantendo formulário enxuto e bloqueia Lacuna no Free", async () => {
    const mock = createReviewsBackendMock(SAMPLE_ITEMS, {
      planType: "FREE",
      emailVerified: true,
      initialErrorNotes: [],
    });

    renderReviewsRoute();

    const toggleBtn = await screen.findByRole("button", { name: /caderno de erros/i });
    fireEvent.click(toggleBtn);

    const panel = await screen.findByRole("region", { name: /caderno de erros de teoria do crime/i });
    // Por padrão, campos extras ficam recolhidos para manter a interface limpa
    expect(within(panel).queryByLabelText(/gabarito/i)).not.toBeInTheDocument();
    expect(within(panel).queryByLabelText(/link da questão/i)).not.toBeInTheDocument();

    fireEvent.click(within(panel).getByRole("button", { name: /\+ gabarito, link e lacuna/i }));

    expect(within(panel).getByLabelText(/gabarito/i)).toBeInTheDocument();
    expect(within(panel).getByLabelText(/link da questão/i)).toBeInTheDocument();
    expect(within(panel).getByRole("button", { name: /lacuna/i })).toBeDisabled();

    fireEvent.change(within(panel).getByLabelText(/resumo do erro/i), {
      target: { value: "Erro de proibição exclui a culpabilidade?" },
    });
    fireEvent.change(within(panel).getByLabelText(/gabarito/i), {
      target: { value: "Sim, quando inevitável" },
    });
    fireEvent.change(within(panel).getByLabelText(/link da questão/i), {
      target: { value: "https://www.tecconcursos.com.br/questoes/999" },
    });
    fireEvent.click(within(panel).getByRole("button", { name: /adicionar anotação/i }));

    expect(
      await within(panel).findByText(/sim, quando inevitável/i),
    ).toBeInTheDocument();
    expect(mock.errorNotesStore[0]?.answer).toBe("Sim, quando inevitável");
    expect(mock.errorNotesStore[0]?.questionUrl).toBe("https://www.tecconcursos.com.br/questoes/999");
  }, 15000);

  it("gera rascunhos de flashcards com IA dentro do modal, descarta indesejado e salva os aprovados no tópico", async () => {
    const mock = createReviewsBackendMock(SAMPLE_ITEMS, {
      planType: "PRO",
      emailVerified: true,
      analysisRemaining: 60,
      initialErrorNotes: [],
    });

    renderReviewsRoute();

    fireEvent.click(
      await screen.findByRole("button", { name: /treinar em flashcards \(0\)/i }),
    );
    const dialog = await screen.findByRole(
      "dialog",
      { name: /flashcards anki/i },
      { timeout: 5000 },
    );

    fireEvent.click(within(dialog).getByRole("button", { name: /^novo flashcard$/i }));
    fireEvent.click(within(dialog).getByRole("button", { name: /gerar com ia/i }));

    expect(
      await within(dialog).findByText(/60 restantes neste mês \(60\/60\)/i),
    ).toBeInTheDocument();

    fireEvent.change(
      within(dialog).getByLabelText(/texto base para gerar flashcards com ia/i),
      {
        target: {
          value: "O prazo decadencial do mandado de segurança é de 120 dias e contra Ministro julga o STJ.",
        },
      },
    );
    fireEvent.click(within(dialog).getByRole("button", { name: /gerar rascunhos com ia/i }));

    expect(
      await within(dialog).findByText(/qual o prazo decadencial para impetrar mandado de segurança\?/i),
    ).toBeInTheDocument();
    expect(within(dialog).getByText(/2 rascunhos gerados/i)).toBeInTheDocument();

    // Descarta o 1º rascunho e salva apenas o 2º (Cloze)
    const discardButtons = within(dialog).getAllByRole("button", {
      name: /descartar rascunho/i,
    });
    fireEvent.click(discardButtons[0]);
    expect(within(dialog).getByText(/1 rascunho gerado/i)).toBeInTheDocument();

    fireEvent.click(within(dialog).getByRole("button", { name: /salvar flashcards \(1\)/i }));

    await waitFor(() => {
      expect(mock.errorNotesStore).toHaveLength(1);
      expect(mock.errorNotesStore[0]?.cardType).toBe("CLOZE");
    });

    // Já aparece no deck pronto para estudar e cota atualizou para 59/60
    expect(await within(dialog).findByText("1 / 1")).toBeInTheDocument();
    fireEvent.click(within(dialog).getByRole("button", { name: /^fechar$/i }));
    expect(
      await screen.findByRole("button", { name: /treinar em flashcards \(1\)/i }),
    ).toBeInTheDocument();
  }, 15000);

  it("permite usuário Pro enviar print de questão para gerar flashcards com IA e bloqueia envio no Free", async () => {
    createReviewsBackendMock(SAMPLE_ITEMS, {
      planType: "FREE",
      emailVerified: true,
      analysisRemaining: 8,
      initialErrorNotes: [],
    });

    const freeRender = renderReviewsRoute();
    fireEvent.click(await screen.findByRole("button", { name: /treinar em flashcards \(0\)/i }));
    const freeDialog = await screen.findByRole("dialog", { name: /flashcards anki/i });
    fireEvent.click(within(freeDialog).getByRole("button", { name: /^novo flashcard$/i }));
    fireEvent.click(within(freeDialog).getByRole("button", { name: /gerar com ia/i }));

    const freeFileInput = within(freeDialog).getByLabelText(/anexar print ou foto da questão/i);
    expect(freeFileInput).toBeDisabled();
    freeRender.unmount();

    const mock = createReviewsBackendMock(SAMPLE_ITEMS, {
      planType: "PRO",
      emailVerified: true,
      analysisRemaining: 60,
      initialErrorNotes: [],
    });

    renderReviewsRoute();
    fireEvent.click(await screen.findByRole("button", { name: /treinar em flashcards \(0\)/i }));
    const proDialog = await screen.findByRole("dialog", { name: /flashcards anki/i });
    fireEvent.click(within(proDialog).getByRole("button", { name: /^novo flashcard$/i }));
    fireEvent.click(within(proDialog).getByRole("button", { name: /gerar com ia/i }));

    const file = new File(["fake-png-content-123456"], "questao-fgv.png", { type: "image/png" });
    const proFileInput = within(proDialog).getByLabelText(/anexar print ou foto da questão/i);
    expect(proFileInput).toBeEnabled();
    fireEvent.change(proFileInput, { target: { files: [file] } });

    expect(await within(proDialog).findByAltText(/prévia do print/i)).toBeInTheDocument();

    fireEvent.click(within(proDialog).getByRole("button", { name: /gerar rascunhos com ia/i }));

    await waitFor(() => {
      expect(mock.flashcardGeneratePayloads).toHaveLength(1);
    });
    expect(mock.flashcardGeneratePayloads[0]).toMatchObject({
      imageMimeType: "image/png",
      sourceText: "",
    });
    expect(typeof mock.flashcardGeneratePayloads[0]?.imageBase64).toBe("string");
    expect((mock.flashcardGeneratePayloads[0]?.imageBase64 as string).length).toBeGreaterThan(0);
  }, 15000);

  it("gera mini-simulado inédito com IA para usuário Pro, exibe gabarito comentado e salva erro no caderno", async () => {
    createReviewsBackendMock(SAMPLE_ITEMS, {
      planType: "FREE",
      emailVerified: true,
      analysisRemaining: 8,
      initialErrorNotes: [],
    });

    const freeMount = renderReviewsRoute();
    fireEvent.click(await screen.findByRole("button", { name: /mini-simulado ia/i }));
    const freeDialog = await screen.findByRole("dialog", { name: /mini-simulado inédito ia/i });
    expect(within(freeDialog).getByText(/exclusivo do plano pro/i)).toBeInTheDocument();
    expect(within(freeDialog).getByRole("button", { name: /gerar mini-simulado/i })).toBeDisabled();
    freeMount.unmount();

    const mock = createReviewsBackendMock(SAMPLE_ITEMS, {
      planType: "PRO",
      emailVerified: true,
      analysisRemaining: 60,
      initialErrorNotes: [],
    });

    renderReviewsRoute();
    fireEvent.click(await screen.findByRole("button", { name: /mini-simulado ia/i }));
    const dialog = await screen.findByRole("dialog", { name: /mini-simulado inédito ia/i });

    fireEvent.click(within(dialog).getByRole("button", { name: /gerar mini-simulado/i }));

    await waitFor(() => {
      expect(mock.miniMockExamPayloads).toHaveLength(1);
    });
    expect(
      await within(dialog).findByText(/diante de pronome possessivo feminino singular/i),
    ).toBeInTheDocument();

    // Erra questão 1 escolhendo "Certo" -> mostra feedback comentado e botão de salvar erro
    const q1Card = within(dialog)
      .getByText(/diante de pronome possessivo feminino singular/i)
      .closest("article");
    expect(q1Card).not.toBeNull();
    fireEvent.click(within(q1Card as HTMLElement).getByRole("button", { name: /^certo$/i }));

    expect(
      await within(q1Card as HTMLElement).findByText(/emprego da crase diante de possessivo feminino singular é facultativo/i),
    ).toBeInTheDocument();

    fireEvent.click(
      within(q1Card as HTMLElement).getByRole("button", { name: /salvar no caderno de erros/i }),
    );
    await waitFor(() => {
      expect(mock.errorNotesStore).toHaveLength(1);
    });
    expect(mock.errorNotesStore[0]?.topicId).toBe("top-crase");
    expect(await within(q1Card as HTMLElement).findByText(/salvo no caderno/i)).toBeInTheDocument();
  }, 15000);

  it("abre modal Novo Flashcard pré-preenchido via URL da extensão e via postMessage seguro", async () => {
    const mock = createReviewsBackendMock(SAMPLE_ITEMS, {
      planType: "FREE",
      emailVerified: true,
      initialErrorNotes: [],
    });

    const firstRender = renderReviewsRoute(
      "/revisoes?importFlashcard=1&source=TEC_CONCURSOS&summary=Outorga+transfere+titularidade%3F&answer=Certo&details=Mediante+lei.&sourceUrl=https%3A%2F%2Fwww.tecconcursos.com.br%2Fs%2FQ500",
    );

    const dialog = await screen.findByRole(
      "dialog",
      { name: /flashcards anki/i },
      { timeout: 5000 },
    );
    expect(
      within(dialog).getByLabelText(/pergunta ou resumo do erro \(frente do flashcard\)/i),
    ).toHaveValue("Outorga transfere titularidade?");
    expect(within(dialog).getByLabelText(/gabarito/i)).toHaveValue("Certo");
    expect(
      within(dialog).getByLabelText(/detalhes do erro e explicação/i),
    ).toHaveValue("Mediante lei.");
    expect(within(dialog).getByLabelText(/link da questão/i)).toHaveValue(
      "https://www.tecconcursos.com.br/s/Q500",
    );

    fireEvent.click(within(dialog).getByRole("button", { name: /salvar flashcard/i }));
    await waitFor(() => {
      expect(mock.errorNotesStore).toHaveLength(1);
    });
    expect(mock.errorNotesStore[0]?.answer).toBe("Certo");
    firstRender.unmount();

    // Agora testa recebimento em tempo real via window.postMessage
    createReviewsBackendMock(SAMPLE_ITEMS, {
      planType: "FREE",
      emailVerified: true,
      initialErrorNotes: [],
    });
    renderReviewsRoute("/revisoes");
    await screen.findByRole("heading", { name: /revisões inteligentes/i });

    // Origem externa deve ser ignorada
    window.dispatchEvent(
      new MessageEvent("message", {
        origin: "https://evil.example",
        data: {
          type: "APROVAFLOW_IMPORT_FLASHCARD",
          payload: { source: "QCONCURSOS", summary: "Malicioso" },
        },
      }),
    );
    expect(screen.queryByRole("dialog", { name: /flashcards anki/i })).not.toBeInTheDocument();

    // Mesma origem abre e preenche modal
    window.dispatchEvent(
      new MessageEvent("message", {
        origin: window.location.origin,
        source: window,
        data: {
          type: "APROVAFLOW_IMPORT_FLASHCARD",
          payload: {
            source: "QCONCURSOS",
            summary: "Crase diante de possessivo é facultativa?",
            answer: "Sim",
            details: "Regra clássica de regência.",
            sourceUrl: "https://www.qconcursos.com/questoes/321",
          },
        },
      }),
    );

    const postMsgDialog = await screen.findByRole(
      "dialog",
      { name: /flashcards anki/i },
      { timeout: 5000 },
    );
    expect(
      await within(postMsgDialog).findByLabelText(
        /pergunta ou resumo do erro \(frente do flashcard\)/i,
      ),
    ).toHaveValue("Crase diante de possessivo é facultativa?");
    expect(within(postMsgDialog).getByLabelText(/gabarito/i)).toHaveValue("Sim");
  }, 15000);

  it("preserva checklist rápido, filtro Somente para hoje e mini-simulado ao trocar de página e voltar", async () => {
    const backend = createReviewsBackendMock(SAMPLE_ITEMS, {
      planType: "PRO",
      emailVerified: true,
      analysisRemaining: 50,
    });
    renderReviewsRoute();

    expect(await screen.findByText("Teoria do Crime")).toBeInTheDocument();

    // 1. Marca filtro "Somente para hoje / vencidas" e gera checklist rápido com IA
    fireEvent.click(screen.getByRole("checkbox", { name: /somente para hoje/i }));
    fireEvent.click(screen.getByRole("button", { name: /gerar checklist rápido/i }));

    expect(
      await screen.findByText(/lacuna entre excludentes de ilicitude e culpabilidade/i),
    ).toBeInTheDocument();

    // 2. Abre Mini-simulado IA, gera e responde questão 1
    fireEvent.click(screen.getByRole("button", { name: /mini-simulado ia/i }));
    const simDialog = await screen.findByRole("dialog", { name: /mini-simulado inédito ia/i });
    fireEvent.click(within(simDialog).getByRole("button", { name: /gerar mini-simulado/i }));
    expect(
      await within(simDialog).findByText(/diante de pronome possessivo feminino singular/i),
    ).toBeInTheDocument();
    const q1 = within(simDialog)
      .getByText(/diante de pronome possessivo feminino singular/i)
      .closest("article") as HTMLElement;
    fireEvent.click(within(q1).getByRole("button", { name: /^errado$/i }));
    fireEvent.click(within(simDialog).getByRole("button", { name: /fechar mini-simulado/i }));

    // 3. Muda de rota para /foco (desmonta SmartReviewsPage) e volta para /revisoes
    fireEvent.click(screen.getByRole("link", { name: /^foco$/i }));
    expect(await screen.findByRole("heading", { name: /foco \/ cronômetro/i })).toBeInTheDocument();

    fireEvent.click(screen.getByRole("link", { name: /^revisões$/i }));
    expect(await screen.findByText("Teoria do Crime")).toBeInTheDocument();

    // Filtro, checklist e mini-simulado (sem nova chamada de IA) devem estar preservados
    expect(screen.getByRole("checkbox", { name: /somente para hoje/i })).toBeChecked();
    expect(
      await screen.findByText(/lacuna entre excludentes de ilicitude e culpabilidade/i),
    ).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /checklist gerado/i })).toBeDisabled();
    expect(backend.criticalSummaryPosts).toHaveLength(1);

    fireEvent.click(screen.getByRole("button", { name: /mini-simulado ia/i }));
    const reopenedSim = await screen.findByRole("dialog", { name: /mini-simulado inédito ia/i });
    expect(
      within(reopenedSim).getByText(/diante de pronome possessivo feminino singular/i),
    ).toBeInTheDocument();
    expect(within(reopenedSim).getByText(/você acertou!/i)).toBeInTheDocument();
    expect(backend.miniMockExamPayloads).toHaveLength(1);
  }, 15000);
});
