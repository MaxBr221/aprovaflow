import type { AxiosAdapter, InternalAxiosRequestConfig } from "axios";
import { AxiosError } from "axios";
import { act, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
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
  currentStreakDays: 3,
  lastStudyDate: "2026-12-27",
  createdAt: "2026-12-26T12:00:00Z",
};

interface MockScenario {
  plans: Array<{
    id: string;
    name: string;
    description: string | null;
    examDate: string | null;
    active: boolean;
    createdAt: string;
    updatedAt: string;
  }>;
  subjectsByPlan: Record<
    string,
    Array<{
      id: string;
      planId: string;
      name: string;
      colorHex: string;
      weight: number;
      cycleOrder: number;
      createdAt: string;
      updatedAt: string;
    }>
  >;
  topicsBySubject: Record<
    string,
    Array<{
      id: string;
      subjectId: string;
      name: string;
      externalQuestionsUrl: string | null;
      completed: boolean;
      sortOrder: number;
      createdAt: string;
      updatedAt: string;
    }>
  >;
  fatigueAlert?: {
    level: "INSUFFICIENT_DATA" | "NORMAL" | "ATTENTION" | "HIGH_FATIGUE";
    continuousMinutes: number;
    baselineAccuracyRate: number | null;
    currentAccuracyRate: number | null;
    accuracyDropPoints: number | null;
    message: string;
  } | null;
}

function createFocusBackendMock(scenario: MockScenario) {
  const sessionPosts: Array<Record<string, unknown>> = [];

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
      return reply(200, SAMPLE_USER);
    }
    if (method === "GET" && url === "/api/v1/users/me/entitlements") {
      return reply(200, {
        planType: "FREE",
        maxPlans: 1,
        currentPlansCount: scenario.plans.length,
        canCreateMorePlans: scenario.plans.length < 1,
        sessionHistoryDays: 7,
        allowedAnalyticsRanges: ["week"],
      });
    }
    if (method === "GET" && url === "/api/v1/plans") {
      return reply(200, scenario.plans);
    }

    const subjectsMatch = url.match(/^\/api\/v1\/plans\/([^/]+)\/subjects$/);
    if (method === "GET" && subjectsMatch) {
      return reply(200, scenario.subjectsByPlan[subjectsMatch[1]] ?? []);
    }

    const topicsMatch = url.match(/^\/api\/v1\/subjects\/([^/]+)\/topics$/);
    if (method === "GET" && topicsMatch) {
      return reply(200, scenario.topicsBySubject[topicsMatch[1]] ?? []);
    }

    if (method === "POST" && url === "/api/v1/sessions") {
      const payload = body as {
        topicId: string;
        studyType: string;
        durationSeconds: number;
        questionsAttempted: number;
        questionsCorrect: number;
        startedAt?: string;
        finishedAt?: string;
      };
      sessionPosts.push(payload);

      return reply(201, {
        session: {
          id: "sess-1",
          topicId: payload.topicId,
          studyType: payload.studyType,
          durationSeconds: payload.durationSeconds,
          questionsAttempted: payload.questionsAttempted,
          questionsCorrect: payload.questionsCorrect,
          accuracyRate:
            payload.questionsAttempted > 0
              ? Number(((payload.questionsCorrect * 100) / payload.questionsAttempted).toFixed(2))
              : null,
          startedAt: payload.startedAt ?? "2026-12-28T15:00:00Z",
          finishedAt: payload.finishedAt ?? "2026-12-28T15:25:00Z",
          createdAt: "2026-12-28T15:25:00Z",
        },
        reviewSchedule: {
          id: "rev-1",
          topicId: payload.topicId,
          accuracyRate: 80.0,
          status: "MASTERED",
          lastStudiedAt: "2026-12-28T15:25:00Z",
          nextReviewDate: "2027-01-27",
        },
        currentStreakDays: 4,
        lastStudyDate: "2026-12-28",
        fatigueAlert: scenario.fatigueAlert ?? null,
      });
    }

    return reply(404, { detail: `Rota não mapeada: ${method} ${url}` });
  };

  apiClient.defaults.adapter = adapter;
  return { sessionPosts };
}

function renderFocusRoute(route = "/foco") {
  setStoredAccessToken("valid-jwt");
  return render(
    <MemoryRouter initialEntries={[route]}>
      <AuthProvider googleClientId="test-client-id">
        <App />
      </AuthProvider>
    </MemoryRouter>,
  );
}

describe("Tela Foco / Cronômetro (SES-04)", () => {
  beforeEach(() => {
    localStorage.clear();
    document.title = "AprovaFlow";
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it("pré-seleciona ?topicId=, exibe caderno Tec/QC, mantém precisão por timestamp e registra sessão via modal", async () => {
    let fakeNowMs = Date.parse("2026-12-28T18:00:00.000Z");
    vi.spyOn(Date, "now").mockImplementation(() => fakeNowMs);

    const backend = createFocusBackendMock({
      plans: [
        {
          id: "plan-active",
          name: "Polícia Federal",
          description: null,
          examDate: null,
          active: true,
          createdAt: "2026-12-26T12:00:00Z",
          updatedAt: "2026-12-26T12:00:00Z",
        },
      ],
      subjectsByPlan: {
        "plan-active": [
          {
            id: "sub-1",
            planId: "plan-active",
            name: "Língua Portuguesa",
            colorHex: "#2563EB",
            weight: 3,
            cycleOrder: 0,
            createdAt: "2026-12-26T12:00:00Z",
            updatedAt: "2026-12-26T12:00:00Z",
          },
          {
            id: "sub-2",
            planId: "plan-active",
            name: "Direito Penal",
            colorHex: "#DC2626",
            weight: 3,
            cycleOrder: 1,
            createdAt: "2026-12-26T12:00:00Z",
            updatedAt: "2026-12-26T12:00:00Z",
          },
        ],
      },
      topicsBySubject: {
        "sub-1": [
          {
            id: "top-1",
            subjectId: "sub-1",
            name: "Crase",
            externalQuestionsUrl: null,
            completed: false,
            sortOrder: 0,
            createdAt: "2026-12-26T12:00:00Z",
            updatedAt: "2026-12-26T12:00:00Z",
          },
        ],
        "sub-2": [
          {
            id: "top-2",
            subjectId: "sub-2",
            name: "Teoria do Crime",
            externalQuestionsUrl: "https://www.tecconcursos.com.br/s/Q777",
            completed: false,
            sortOrder: 0,
            createdAt: "2026-12-26T12:00:00Z",
            updatedAt: "2026-12-26T12:00:00Z",
          },
        ],
      },
    });

    renderFocusRoute("/foco?topicId=top-2");

    expect(
      await screen.findByRole("heading", { name: /foco \/ cronômetro/i }),
    ).toBeInTheDocument();

    // Pré-seleção automática de matéria e tópico via ?topicId=top-2
    const topicSelect = (await screen.findByLabelText(/tópico de estudo/i)) as HTMLSelectElement;
    await waitFor(() => {
      expect(topicSelect.value).toBe("top-2");
    });

    const externalLink = await screen.findByRole("link", {
      name: /abrir caderno no tec\/qc/i,
    });
    expect(externalLink).toHaveAttribute("href", "https://www.tecconcursos.com.br/s/Q777");
    expect(externalLink).toHaveAttribute("rel", "noopener noreferrer");

    // 1. Inicia cronômetro e simula 25 minutos em aba de segundo plano via visibilitychange
    fireEvent.click(screen.getByRole("button", { name: /^iniciar$/i }));
    fakeNowMs += 25 * 60 * 1000;
    fireEvent(document, new Event("visibilitychange"));

    expect(await screen.findByText("00:25:00")).toBeInTheDocument();

    // 2. Pausa (tempo pausado de 10 minutos não altera 00:25:00) e finaliza para abrir modal
    fireEvent.click(screen.getByRole("button", { name: /^pausar$/i }));
    fakeNowMs += 10 * 60 * 1000;
    expect(screen.getByText("00:25:00")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /^finalizar$/i }));

    const dialog = await screen.findByRole("dialog", { name: /registrar sessão de estudo/i });
    expect(within(dialog).getByText("00:25:00")).toBeInTheDocument();

    // 3. Preenche modal rápido de 5 segundos e confirma envio
    fireEvent.click(within(dialog).getByRole("button", { name: /^questões$/i }));
    fireEvent.change(within(dialog).getByLabelText(/questões resolvidas/i), {
      target: { value: "20" },
    });
    fireEvent.change(within(dialog).getByLabelText(/^acertos$/i), {
      target: { value: "16" },
    });
    fireEvent.click(within(dialog).getByRole("button", { name: /registrar sessão/i }));

    await waitFor(() => {
      expect(backend.sessionPosts).toHaveLength(1);
    });
    expect(backend.sessionPosts[0]).toMatchObject({
      topicId: "top-2",
      studyType: "QUESTIONS",
      durationSeconds: 1500,
      questionsAttempted: 20,
      questionsCorrect: 16,
    });

    // Modal fecha, resumo da revisão aparece e ofensiva do cabeçalho sobe de 3d -> 4d
    await waitFor(() => {
      expect(
        screen.queryByRole("dialog", { name: /registrar sessão de estudo/i }),
      ).not.toBeInTheDocument();
    });
    expect(await screen.findByText(/sessão registrada/i)).toBeInTheDocument();
    expect(screen.getByText(/dominado/i)).toBeInTheDocument();
    expect(screen.getByText("4d")).toBeInTheDocument();
  }, 15000);

  it("exibe estado vazio quando não há tópicos e valida acertos <= resolvidas no modal", async () => {
    const emptyScenario: MockScenario = {
      plans: [],
      subjectsByPlan: {},
      topicsBySubject: {},
    };
    createFocusBackendMock(emptyScenario);

    const { unmount } = renderFocusRoute("/foco");
    expect(
      await screen.findByText(/cadastre um edital e tópicos para iniciar o cronômetro/i),
    ).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /ir para meus editais/i })).toHaveAttribute(
      "href",
      "/editais",
    );
    unmount();

    // Validação local no modal de finalização
    let fakeNowMs = Date.parse("2026-12-28T19:00:00.000Z");
    vi.spyOn(Date, "now").mockImplementation(() => fakeNowMs);

    const backend = createFocusBackendMock({
      plans: [
        {
          id: "plan-1",
          name: "Tribunais",
          description: null,
          examDate: null,
          active: true,
          createdAt: "2026-12-26T12:00:00Z",
          updatedAt: "2026-12-26T12:00:00Z",
        },
      ],
      subjectsByPlan: {
        "plan-1": [
          {
            id: "sub-1",
            planId: "plan-1",
            name: "Constitucional",
            colorHex: "#7C3AED",
            weight: 3,
            cycleOrder: 0,
            createdAt: "2026-12-26T12:00:00Z",
            updatedAt: "2026-12-26T12:00:00Z",
          },
        ],
      },
      topicsBySubject: {
        "sub-1": [
          {
            id: "top-1",
            subjectId: "sub-1",
            name: "Direitos Fundamentais",
            externalQuestionsUrl: null,
            completed: false,
            sortOrder: 0,
            createdAt: "2026-12-26T12:00:00Z",
            updatedAt: "2026-12-26T12:00:00Z",
          },
        ],
      },
    });

    renderFocusRoute("/foco");
    const topicSelect = (await screen.findByLabelText(/tópico de estudo/i)) as HTMLSelectElement;
    await waitFor(() => {
      expect(topicSelect.value).toBe("top-1");
    });

    fireEvent.click(screen.getByRole("button", { name: /^iniciar$/i }));
    fakeNowMs += 60 * 1000;
    fireEvent.click(screen.getByRole("button", { name: /^finalizar$/i }));

    const dialog = await screen.findByRole("dialog", { name: /registrar sessão de estudo/i });
    fireEvent.change(within(dialog).getByLabelText(/questões resolvidas/i), {
      target: { value: "5" },
    });
    fireEvent.change(within(dialog).getByLabelText(/^acertos$/i), {
      target: { value: "7" },
    });
    fireEvent.click(within(dialog).getByRole("button", { name: /registrar sessão/i }));

    expect(
      await within(dialog).findByRole("alert"),
    ).toHaveTextContent(/acertos não pode ser maior que questões resolvidas/i);
    expect(backend.sessionPosts).toHaveLength(0);
  }, 15000);

  it("exibe alerta imediato de fadiga quando a sessão finalizada registra queda de desempenho", async () => {
    let fakeNowMs = Date.parse("2026-12-28T14:00:00.000Z");
    vi.spyOn(Date, "now").mockImplementation(() => fakeNowMs);

    createFocusBackendMock({
      plans: [
        {
          id: "plan-1",
          name: "Polícia Federal",
          description: null,
          examDate: null,
          active: true,
          createdAt: "2026-12-26T12:00:00Z",
          updatedAt: "2026-12-26T12:00:00Z",
        },
      ],
      subjectsByPlan: {
        "plan-1": [
          {
            id: "sub-1",
            planId: "plan-1",
            name: "Direito Penal",
            colorHex: "#DC2626",
            weight: 3,
            cycleOrder: 0,
            createdAt: "2026-12-26T12:00:00Z",
            updatedAt: "2026-12-26T12:00:00Z",
          },
        ],
      },
      topicsBySubject: {
        "sub-1": [
          {
            id: "top-1",
            subjectId: "sub-1",
            name: "Teoria do Crime",
            externalQuestionsUrl: null,
            completed: false,
            sortOrder: 0,
            createdAt: "2026-12-26T12:00:00Z",
            updatedAt: "2026-12-26T12:00:00Z",
          },
        ],
      },
      fatigueAlert: {
        level: "HIGH_FATIGUE",
        continuousMinutes: 75,
        baselineAccuracyRate: 85.0,
        currentAccuracyRate: 60.0,
        accuracyDropPoints: 25.0,
        message:
          "Fadiga alta após 75 min de estudo contínuo: acerto caiu de 85.00% para 60.00% (-25.00 p.p.). Recomendamos uma pausa de 15 minutos.",
      },
    });

    renderFocusRoute("/foco");
    const topicSelect = (await screen.findByLabelText(/tópico de estudo/i)) as HTMLSelectElement;
    await waitFor(() => {
      expect(topicSelect.value).toBe("top-1");
    });

    fireEvent.click(screen.getByRole("button", { name: /^iniciar$/i }));
    fakeNowMs += 35 * 60 * 1000;
    fireEvent.click(screen.getByRole("button", { name: /^finalizar$/i }));

    const dialog = await screen.findByRole("dialog", { name: /registrar sessão de estudo/i });
    fireEvent.change(within(dialog).getByLabelText(/questões resolvidas/i), {
      target: { value: "15" },
    });
    fireEvent.change(within(dialog).getByLabelText(/^acertos$/i), {
      target: { value: "9" },
    });
    fireEvent.click(within(dialog).getByRole("button", { name: /registrar sessão/i }));

    const fatigueAlert = await screen.findByRole("alert", { name: /alerta de fadiga/i });
    expect(fatigueAlert).toHaveTextContent(/fadiga alta/i);
    expect(fatigueAlert).toHaveTextContent(/75 min/i);
    expect(fatigueAlert).toHaveTextContent(/85,0%/i);
    expect(fatigueAlert).toHaveTextContent(/60,0%/i);
    expect(fatigueAlert).toHaveTextContent(/-25,0 p\.p\./i);
    expect(fatigueAlert).toHaveTextContent(/recomendamos uma pausa de 15 minutos/i);
  }, 15000);

  it("importa placar da extensão via URL, vincula tópico pela externalQuestionsUrl e preserva ao finalizar o cronômetro", async () => {
    let fakeNowMs = Date.parse("2026-12-28T16:00:00.000Z");
    vi.spyOn(Date, "now").mockImplementation(() => fakeNowMs);

    const backend = createFocusBackendMock({
      plans: [
        {
          id: "plan-1",
          name: "Polícia Federal",
          description: null,
          examDate: null,
          active: true,
          createdAt: "2026-12-26T12:00:00Z",
          updatedAt: "2026-12-26T12:00:00Z",
        },
      ],
      subjectsByPlan: {
        "plan-1": [
          {
            id: "sub-1",
            planId: "plan-1",
            name: "Português",
            colorHex: "#2563EB",
            weight: 2,
            cycleOrder: 0,
            createdAt: "2026-12-26T12:00:00Z",
            updatedAt: "2026-12-26T12:00:00Z",
          },
          {
            id: "sub-2",
            planId: "plan-1",
            name: "Direito Penal",
            colorHex: "#DC2626",
            weight: 3,
            cycleOrder: 1,
            createdAt: "2026-12-26T12:00:00Z",
            updatedAt: "2026-12-26T12:00:00Z",
          },
        ],
      },
      topicsBySubject: {
        "sub-1": [
          {
            id: "top-1",
            subjectId: "sub-1",
            name: "Crase",
            externalQuestionsUrl: null,
            completed: false,
            sortOrder: 0,
            createdAt: "2026-12-26T12:00:00Z",
            updatedAt: "2026-12-26T12:00:00Z",
          },
        ],
        "sub-2": [
          {
            id: "top-2",
            subjectId: "sub-2",
            name: "Teoria do Crime",
            externalQuestionsUrl: "https://www.tecconcursos.com.br/s/Q777",
            completed: false,
            sortOrder: 0,
            createdAt: "2026-12-26T12:00:00Z",
            updatedAt: "2026-12-26T12:00:00Z",
          },
        ],
      },
    });

    renderFocusRoute(
      "/foco?importScoreboard=1&source=TEC_CONCURSOS&attempted=25&correct=18&sourceUrl=https%3A%2F%2Fwww.tecconcursos.com.br%2Fs%2FQ777",
    );

    const topicSelect = (await screen.findByLabelText(/tópico de estudo/i)) as HTMLSelectElement;
    await waitFor(() => {
      expect(topicSelect.value).toBe("top-2");
    });

    const importedBanner = await screen.findByRole("status", {
      name: /placar importado da extensão/i,
    });
    expect(importedBanner).toHaveTextContent(/tec concursos/i);
    expect(importedBanner).toHaveTextContent(/25 resolvidas/i);
    expect(importedBanner).toHaveTextContent(/18 acertos/i);
    expect(importedBanner).toHaveTextContent(/72,0%/i);

    fireEvent.click(screen.getByRole("button", { name: /^iniciar$/i }));
    fakeNowMs += 15 * 60 * 1000;
    fireEvent.click(screen.getByRole("button", { name: /^finalizar$/i }));

    const dialog = await screen.findByRole("dialog", { name: /registrar sessão de estudo/i });
    expect(within(dialog).getByRole("button", { name: /^questões$/i })).toHaveAttribute(
      "aria-pressed",
      "true",
    );
    expect(
      (within(dialog).getByLabelText(/questões resolvidas/i) as HTMLInputElement).value,
    ).toBe("25");
    expect((within(dialog).getByLabelText(/^acertos$/i) as HTMLInputElement).value).toBe("18");

    fireEvent.click(within(dialog).getByRole("button", { name: /registrar sessão/i }));

    await waitFor(() => {
      expect(backend.sessionPosts).toHaveLength(1);
    });
    expect(backend.sessionPosts[0]).toMatchObject({
      topicId: "top-2",
      studyType: "QUESTIONS",
      durationSeconds: 900,
      questionsAttempted: 25,
      questionsCorrect: 18,
    });
  }, 15000);

  it("recebe placar via postMessage na mesma origem durante o cronômetro e ignora origens externas", async () => {
    let fakeNowMs = Date.parse("2026-12-28T17:00:00.000Z");
    vi.spyOn(Date, "now").mockImplementation(() => fakeNowMs);

    createFocusBackendMock({
      plans: [
        {
          id: "plan-1",
          name: "Tribunais",
          description: null,
          examDate: null,
          active: true,
          createdAt: "2026-12-26T12:00:00Z",
          updatedAt: "2026-12-26T12:00:00Z",
        },
      ],
      subjectsByPlan: {
        "plan-1": [
          {
            id: "sub-1",
            planId: "plan-1",
            name: "Constitucional",
            colorHex: "#7C3AED",
            weight: 3,
            cycleOrder: 0,
            createdAt: "2026-12-26T12:00:00Z",
            updatedAt: "2026-12-26T12:00:00Z",
          },
        ],
      },
      topicsBySubject: {
        "sub-1": [
          {
            id: "top-1",
            subjectId: "sub-1",
            name: "Direitos Fundamentais",
            externalQuestionsUrl: null,
            completed: false,
            sortOrder: 0,
            createdAt: "2026-12-26T12:00:00Z",
            updatedAt: "2026-12-26T12:00:00Z",
          },
        ],
      },
    });

    renderFocusRoute("/foco");
    const topicSelect = (await screen.findByLabelText(/tópico de estudo/i)) as HTMLSelectElement;
    await waitFor(() => {
      expect(topicSelect.value).toBe("top-1");
    });

    fireEvent.click(screen.getByRole("button", { name: /^iniciar$/i }));
    fakeNowMs += 20 * 60 * 1000;
    fireEvent(document, new Event("visibilitychange"));
    expect(await screen.findByText("00:20:00")).toBeInTheDocument();

    // Mensagem de origem externa deve ser ignorada
    act(() => {
      window.dispatchEvent(
        new MessageEvent("message", {
          origin: "https://evil.example",
          data: {
            type: "APROVAFLOW_IMPORT_SCOREBOARD",
            payload: { source: "QCONCURSOS", attempted: 99, correct: 99 },
          },
        }),
      );
    });
    expect(
      screen.queryByRole("status", { name: /placar importado da extensão/i }),
    ).not.toBeInTheDocument();

    // Mensagem na origem local preenche mantendo o cronômetro em 00:20:00
    act(() => {
      window.dispatchEvent(
        new MessageEvent("message", {
          origin: window.location.origin,
          source: window,
          data: {
            type: "APROVAFLOW_IMPORT_SCOREBOARD",
            payload: {
              source: "QCONCURSOS",
              attempted: 30,
              correct: 24,
              sourceUrl: "https://www.qconcursos.com/questoes",
            },
          },
        }),
      );
    });

    const banner = await screen.findByRole("status", { name: /placar importado da extensão/i });
    expect(banner).toHaveTextContent(/qconcursos/i);
    expect(banner).toHaveTextContent(/30 resolvidas/i);
    expect(banner).toHaveTextContent(/24 acertos/i);
    expect(screen.getByText("00:20:00")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /^finalizar$/i }));
    const dialog = await screen.findByRole("dialog", { name: /registrar sessão de estudo/i });
    expect(
      (within(dialog).getByLabelText(/questões resolvidas/i) as HTMLInputElement).value,
    ).toBe("30");
    expect((within(dialog).getByLabelText(/^acertos$/i) as HTMLInputElement).value).toBe("24");
  }, 15000);

  it("mantém o cronômetro correndo ao navegar para outra tela e voltar, e atualiza o título da aba", async () => {
    let fakeNowMs = Date.parse("2026-12-28T18:00:00.000Z");
    vi.spyOn(Date, "now").mockImplementation(() => fakeNowMs);

    const backend = createFocusBackendMock({
      plans: [
        {
          id: "plan-active",
          name: "Polícia Federal",
          description: null,
          examDate: null,
          active: true,
          createdAt: "2026-12-26T12:00:00Z",
          updatedAt: "2026-12-26T12:00:00Z",
        },
      ],
      subjectsByPlan: {
        "plan-active": [
          {
            id: "sub-1",
            planId: "plan-active",
            name: "Língua Portuguesa",
            colorHex: "#2563EB",
            weight: 3,
            cycleOrder: 0,
            createdAt: "2026-12-26T12:00:00Z",
            updatedAt: "2026-12-26T12:00:00Z",
          },
          {
            id: "sub-2",
            planId: "plan-active",
            name: "Direito Penal",
            colorHex: "#DC2626",
            weight: 3,
            cycleOrder: 1,
            createdAt: "2026-12-26T12:00:00Z",
            updatedAt: "2026-12-26T12:00:00Z",
          },
        ],
      },
      topicsBySubject: {
        "sub-1": [
          {
            id: "top-1",
            subjectId: "sub-1",
            name: "Crase",
            externalQuestionsUrl: null,
            completed: false,
            sortOrder: 0,
            createdAt: "2026-12-26T12:00:00Z",
            updatedAt: "2026-12-26T12:00:00Z",
          },
        ],
        "sub-2": [
          {
            id: "top-2",
            subjectId: "sub-2",
            name: "Teoria do Crime",
            externalQuestionsUrl: null,
            completed: false,
            sortOrder: 0,
            createdAt: "2026-12-26T12:00:00Z",
            updatedAt: "2026-12-26T12:00:00Z",
          },
        ],
      },
    });

    const { unmount } = renderFocusRoute("/foco?topicId=top-2");

    const topicSelect = (await screen.findByLabelText(/tópico de estudo/i)) as HTMLSelectElement;
    await waitFor(() => {
      expect(topicSelect.value).toBe("top-2");
    });

    fireEvent.click(screen.getByRole("button", { name: /^iniciar$/i }));
    fakeNowMs += 5 * 60 * 1000;
    fireEvent(document, new Event("visibilitychange"));

    expect(await screen.findByText("00:05:00")).toBeInTheDocument();
    expect(document.title).toBe("00:05:00 · Teoria do Crime — AprovaFlow");

    // Navega para /editais pelo menu sem perder o cronômetro
    fireEvent.click(screen.getByRole("link", { name: /^editais$/i }));
    expect(await screen.findByRole("heading", { name: /meus editais e ciclo/i })).toBeInTheDocument();

    fakeNowMs += 10 * 60 * 1000;
    fireEvent(document, new Event("visibilitychange"));
    expect(document.title).toBe("00:15:00 · Teoria do Crime — AprovaFlow");

    // Volta para /foco e valida que continuou correndo (não zerou) com o mesmo tópico selecionado
    fireEvent.click(screen.getByRole("link", { name: /^foco$/i }));
    expect(await screen.findByText("00:15:00")).toBeInTheDocument();
    expect(
      ((await screen.findByLabelText(/tópico de estudo/i)) as HTMLSelectElement).value,
    ).toBe("top-2");
    expect(screen.getByRole("button", { name: /^pausar$/i })).toBeInTheDocument();

    // Simula recarregar a aba (recriando a árvore com localStorage preservado)
    unmount();
    fakeNowMs += 2 * 60 * 1000;
    renderFocusRoute("/foco");
    expect(await screen.findByText("00:17:00")).toBeInTheDocument();
    expect(document.title).toBe("00:17:00 · Teoria do Crime — AprovaFlow");

    // Finaliza e salva -> zera e restaura document.title padrão
    fireEvent.click(screen.getByRole("button", { name: /^finalizar$/i }));
    const dialog = await screen.findByRole("dialog", { name: /registrar sessão de estudo/i });
    fireEvent.click(within(dialog).getByRole("button", { name: /registrar sessão/i }));

    await waitFor(() => {
      expect(backend.sessionPosts).toHaveLength(1);
    });
    expect(backend.sessionPosts[0]).toMatchObject({
      topicId: "top-2",
      durationSeconds: 1020,
    });
    await waitFor(() => {
      expect(document.title).toBe("AprovaFlow");
    });
  }, 15000);
});
