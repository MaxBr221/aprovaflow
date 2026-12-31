import type { AxiosAdapter, InternalAxiosRequestConfig } from "axios";
import { AxiosError } from "axios";
import { act, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import App from "@/App";
import { AuthProvider } from "@/auth/AuthContext";
import { apiClient, setStoredAccessToken } from "@/lib/api";
import { toLocalDateTimeInputValue } from "@/study/sessionFormHelpers";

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
  user?: Partial<typeof SAMPLE_USER>;
  planType?: "FREE" | "PRO";
  initialSessions?: Array<{
    id: string;
    topicId: string;
    topicName?: string | null;
    subjectId?: string | null;
    subjectName?: string | null;
    subjectColorHex?: string | null;
    planId?: string | null;
    planName?: string | null;
    studyType: "THEORY" | "REVIEW" | "QUESTIONS" | "LAW";
    durationSeconds: number;
    questionsAttempted: number;
    questionsCorrect: number;
    accuracyRate: number | null;
    startedAt: string;
    finishedAt: string;
    createdAt: string;
  }>;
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
  const sessionPatches: Array<{ id: string; body: Record<string, unknown> }> = [];
  const sessionDeletes: string[] = [];
  const errorNotePosts: Array<{ topicId: string; body: Record<string, unknown> }> = [];
  const sessionsStore = [...(scenario.initialSessions ?? [])];
  const currentPlanType = scenario.planType ?? "FREE";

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
      return reply(200, { ...SAMPLE_USER, ...(scenario.user ?? {}) });
    }
    if (method === "GET" && url === "/api/v1/users/me/entitlements") {
      return reply(200, {
        planType: currentPlanType,
        maxPlans: currentPlanType === "PRO" ? null : 1,
        currentPlansCount: scenario.plans.length,
        canCreateMorePlans: currentPlanType === "PRO" || scenario.plans.length < 1,
        sessionHistoryDays: currentPlanType === "PRO" ? null : 7,
        allowedAnalyticsRanges:
          currentPlanType === "PRO" ? ["week", "month", "quarter", "year"] : ["week"],
      });
    }
    if (method === "GET" && url === "/api/v1/sessions") {
      return reply(200, sessionsStore);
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
        studyType: "THEORY" | "REVIEW" | "QUESTIONS" | "LAW";
        durationSeconds: number;
        questionsAttempted: number;
        questionsCorrect: number;
        startedAt?: string;
        finishedAt?: string;
      };
      sessionPosts.push(payload);

      const createdSession = {
        id: "sess-1",
        topicId: payload.topicId,
        topicName: null,
        subjectId: null,
        subjectName: null,
        subjectColorHex: null,
        planId: null,
        planName: null,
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
      };
      sessionsStore.unshift(createdSession);

      return reply(201, {
        session: createdSession,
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

    const sessionIdMatch = url.match(/^\/api\/v1\/sessions\/([^/]+)$/);
    if (method === "PATCH" && sessionIdMatch) {
      const targetId = sessionIdMatch[1];
      const payload = body as Record<string, unknown>;
      sessionPatches.push({ id: targetId, body: payload });
      const idx = sessionsStore.findIndex((s) => s.id === targetId);
      if (idx < 0) {
        return reply(404, { detail: "Sessão de estudo não encontrada." });
      }
      const prev = sessionsStore[idx];
      const nextTopicId =
        typeof payload.topicId === "string" ? payload.topicId : prev.topicId;
      let nextTopicName = prev.topicName ?? null;
      let nextSubjectId = prev.subjectId ?? null;
      let nextSubjectName = prev.subjectName ?? null;
      let nextSubjectColorHex = prev.subjectColorHex ?? null;
      if (nextTopicId !== prev.topicId) {
        for (const [subjectKey, topicList] of Object.entries(scenario.topicsBySubject)) {
          const matchedTopic = topicList.find((t) => t.id === nextTopicId);
          if (matchedTopic) {
            nextTopicName = matchedTopic.name;
            nextSubjectId = subjectKey;
            const allSubjects = Object.values(scenario.subjectsByPlan).flat();
            const matchedSubject = allSubjects.find((s) => s.id === subjectKey);
            if (matchedSubject) {
              nextSubjectName = matchedSubject.name;
              nextSubjectColorHex = matchedSubject.colorHex;
            }
            break;
          }
        }
      }
      const nextAttempted =
        typeof payload.questionsAttempted === "number"
          ? payload.questionsAttempted
          : prev.questionsAttempted;
      const nextCorrect =
        typeof payload.questionsCorrect === "number"
          ? payload.questionsCorrect
          : prev.questionsCorrect;
      const nextDuration =
        typeof payload.durationSeconds === "number"
          ? payload.durationSeconds
          : prev.durationSeconds;
      const nextType =
        typeof payload.studyType === "string"
          ? (payload.studyType as typeof prev.studyType)
          : prev.studyType;
      const nextStartedAt =
        typeof payload.startedAt === "string" ? payload.startedAt : prev.startedAt;
      const nextFinishedAt =
        typeof payload.finishedAt === "string" ? payload.finishedAt : prev.finishedAt;
      const nextAccuracy =
        nextAttempted > 0 ? Number(((nextCorrect * 100) / nextAttempted).toFixed(2)) : null;
      const updated = {
        ...prev,
        topicId: nextTopicId,
        topicName: nextTopicName,
        subjectId: nextSubjectId,
        subjectName: nextSubjectName,
        subjectColorHex: nextSubjectColorHex,
        studyType: nextType,
        durationSeconds: nextDuration,
        questionsAttempted: nextAttempted,
        questionsCorrect: nextCorrect,
        accuracyRate: nextAccuracy,
        startedAt: nextStartedAt,
        finishedAt: nextFinishedAt,
      };
      sessionsStore[idx] = updated;
      return reply(200, {
        session: updated,
        reviewSchedule: {
          id: "rev-1",
          topicId: updated.topicId,
          accuracyRate: nextAccuracy,
          status: nextAccuracy !== null && nextAccuracy >= 80 ? "MASTERED" : "ATTENTION",
          lastStudiedAt: updated.finishedAt,
          nextReviewDate: "2027-01-27",
        },
        currentStreakDays: 5,
        lastStudyDate: "2026-12-29",
        fatigueAlert: null,
      });
    }

    if (method === "DELETE" && sessionIdMatch) {
      const targetId = sessionIdMatch[1];
      sessionDeletes.push(targetId);
      const idx = sessionsStore.findIndex((s) => s.id === targetId);
      if (idx < 0) {
        return reply(404, { detail: "Sessão de estudo não encontrada." });
      }
      sessionsStore.splice(idx, 1);
      return reply(200, {
        deletedSessionId: targetId,
        currentStreakDays: 1,
        lastStudyDate: "2026-12-28",
      });
    }

    const errorNoteCreateMatch = url.match(/^\/api\/v1\/topics\/([^/]+)\/error-notes$/);
    if (method === "POST" && errorNoteCreateMatch) {
      const topicId = errorNoteCreateMatch[1];
      const payload = body as { summary: string; details?: string | null; questionUrl?: string | null };
      errorNotePosts.push({ topicId, body: payload });
      return reply(201, {
        id: `err-note-${errorNotePosts.length}`,
        topicId,
        topicName: "Teoria do Crime",
        subjectId: "sub-penal",
        subjectName: "Direito Penal",
        subjectColorHex: "#DC2626",
        summary: payload.summary,
        details: payload.details ?? null,
        questionUrl: payload.questionUrl ?? null,
        resolved: false,
        resolvedAt: null,
        createdAt: "2026-12-31T14:00:00Z",
        updatedAt: "2026-12-31T14:00:00Z",
      });
    }

    return reply(404, { detail: `Rota não mapeada: ${method} ${url}` });
  };

  apiClient.defaults.adapter = adapter;
  return { sessionPosts, sessionPatches, sessionDeletes, errorNotePosts };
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

  it("exibe histórico de sessões com aviso de janela Free 7 dias vs Pro, edita e exclui em 2 cliques sincronizando a ofensiva", async () => {
    const backend = createFocusBackendMock({
      planType: "FREE",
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
      initialSessions: [
        {
          id: "sess-hist-1",
          topicId: "top-1",
          topicName: "Teoria do Crime",
          subjectId: "sub-1",
          subjectName: "Direito Penal",
          subjectColorHex: "#DC2626",
          planId: "plan-active",
          planName: "Polícia Federal",
          studyType: "QUESTIONS",
          durationSeconds: 1800,
          questionsAttempted: 10,
          questionsCorrect: 5,
          accuracyRate: 50,
          startedAt: "2026-12-28T13:00:00Z",
          finishedAt: "2026-12-28T13:30:00Z",
          createdAt: "2026-12-28T13:30:00Z",
        },
      ],
    });

    const firstMount = renderFocusRoute("/foco");

    const historySection = await screen.findByRole("region", { name: /histórico de sessões/i });
    expect(within(historySection).getByText(/últimos 7 dias \(plano free\)/i)).toBeInTheDocument();
    expect(within(historySection).getByText(/direito penal · teoria do crime/i)).toBeInTheDocument();
    expect(within(historySection).getByText(/30 min/i)).toBeInTheDocument();
    expect(within(historySection).getByText(/5\/10/i)).toBeInTheDocument();

    // Edita sessão no modal
    fireEvent.click(within(historySection).getByRole("button", { name: /^editar$/i }));
    const editDialog = await screen.findByRole("dialog", { name: /editar sessão/i });
    fireEvent.change(within(editDialog).getByLabelText(/duração \(minutos\)/i), {
      target: { value: "45" },
    });
    fireEvent.change(within(editDialog).getByLabelText(/acertos/i), {
      target: { value: "9" },
    });
    fireEvent.click(within(editDialog).getByRole("button", { name: /salvar alterações/i }));

    await waitFor(() => {
      expect(backend.sessionPatches).toHaveLength(1);
    });
    expect(backend.sessionPatches[0]).toEqual({
      id: "sess-hist-1",
      body: expect.objectContaining({
        durationSeconds: 2700,
        questionsAttempted: 10,
        questionsCorrect: 9,
      }),
    });
    expect(within(historySection).getByText(/45 min/i)).toBeInTheDocument();
    expect(within(historySection).getByText(/9\/10/i)).toBeInTheDocument();
    expect(screen.getByText("5d")).toBeInTheDocument();

    // Exclui sessão em 2 cliques e atualiza ofensiva no AppShell para 1d
    fireEvent.click(within(historySection).getByRole("button", { name: /^excluir$/i }));
    fireEvent.click(within(historySection).getByRole("button", { name: /confirmar exclusão/i }));

    await waitFor(() => {
      expect(backend.sessionDeletes).toEqual(["sess-hist-1"]);
    });
    expect(within(historySection).queryByText(/direito penal · teoria do crime/i)).not.toBeInTheDocument();
    expect(screen.getByText("1d")).toBeInTheDocument();

    firstMount.unmount();

    // Valida rótulo de histórico completo para plano PRO
    createFocusBackendMock({
      planType: "PRO",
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
      subjectsByPlan: { "plan-active": [] },
      topicsBySubject: {},
      initialSessions: [],
    });
    renderFocusRoute("/foco");
    const proHistorySection = await screen.findByRole("region", { name: /histórico de sessões/i });
    expect(within(proHistorySection).getByText(/histórico completo liberado \(plano pro\)/i)).toBeInTheDocument();
  }, 15000);

  it("permite trocar tópico entre matérias diferentes e sincroniza/edita data e hora de início no modal", async () => {
    const backend = createFocusBackendMock({
      planType: "FREE",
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
            name: "Direito Penal",
            colorHex: "#DC2626",
            weight: 3,
            cycleOrder: 0,
            createdAt: "2026-12-26T12:00:00Z",
            updatedAt: "2026-12-26T12:00:00Z",
          },
          {
            id: "sub-2",
            planId: "plan-active",
            name: "Direito Constitucional",
            colorHex: "#2563EB",
            weight: 2,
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
            name: "Teoria do Crime",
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
            name: "Controle de Constitucionalidade",
            externalQuestionsUrl: null,
            completed: false,
            sortOrder: 0,
            createdAt: "2026-12-26T12:00:00Z",
            updatedAt: "2026-12-26T12:00:00Z",
          },
        ],
      },
      initialSessions: [
        {
          id: "sess-cross-1",
          topicId: "top-1",
          topicName: "Teoria do Crime",
          subjectId: "sub-1",
          subjectName: "Direito Penal",
          subjectColorHex: "#DC2626",
          planId: "plan-active",
          planName: "Polícia Federal",
          studyType: "QUESTIONS",
          durationSeconds: 1800,
          questionsAttempted: 10,
          questionsCorrect: 6,
          accuracyRate: 60,
          startedAt: "2026-12-28T13:00:00Z",
          finishedAt: "2026-12-28T13:30:00Z",
          createdAt: "2026-12-28T13:30:00Z",
        },
      ],
    });

    renderFocusRoute("/foco");

    const historySection = await screen.findByRole("region", { name: /histórico de sessões/i });
    fireEvent.click(within(historySection).getByRole("button", { name: /^editar$/i }));

    const editDialog = await screen.findByRole("dialog", { name: /editar sessão/i });

    // Aguarda catálogo completo carregar tópicos de outras matérias
    await within(editDialog).findByRole("option", {
      name: /direito constitucional — controle de constitucionalidade/i,
    });

    fireEvent.change(within(editDialog).getByLabelText(/^tópico$/i), {
      target: { value: "top-2" },
    });

    // Alterar duração ajusta a prévia do início automaticamente
    fireEvent.change(within(editDialog).getByLabelText(/duração \(minutos\)/i), {
      target: { value: "45" },
    });
    const startedInput = within(editDialog).getByLabelText(
      /data e hora de início/i,
    ) as HTMLInputElement;
    expect(startedInput.value).toBe(toLocalDateTimeInputValue("2026-12-28T12:45:00Z"));

    // Valida client-side início > término antes de chamar a API
    const invalidLaterStart = toLocalDateTimeInputValue("2026-12-28T14:00:00Z");
    fireEvent.change(startedInput, { target: { value: invalidLaterStart } });
    fireEvent.click(within(editDialog).getByRole("button", { name: /salvar alterações/i }));
    expect(await within(editDialog).findByRole("alert")).toHaveTextContent(
      /término da sessão não pode ser anterior ao horário de início/i,
    );
    expect(backend.sessionPatches).toHaveLength(0);

    // Ajusta início manualmente válido e salva
    const validManualStart = toLocalDateTimeInputValue("2026-12-28T12:40:00Z");
    fireEvent.change(startedInput, { target: { value: validManualStart } });
    fireEvent.click(within(editDialog).getByRole("button", { name: /salvar alterações/i }));

    await waitFor(() => {
      expect(backend.sessionPatches).toHaveLength(1);
    });
    expect(backend.sessionPatches[0]).toEqual({
      id: "sess-cross-1",
      body: expect.objectContaining({
        topicId: "top-2",
        durationSeconds: 2700,
        startedAt: new Date(validManualStart).toISOString(),
      }),
    });

    expect(
      await within(historySection).findByText(
        /direito constitucional · controle de constitucionalidade/i,
      ),
    ).toBeInTheDocument();
  }, 15000);

  it("alterna para Modo Pomodoro 25/5, emite alerta visual e sonoro, isola pausas e soma múltiplos ciclos na sessão", async () => {
    let fakeNowMs = Date.parse("2026-12-30T14:00:00.000Z");
    vi.spyOn(Date, "now").mockImplementation(() => fakeNowMs);

    const audioCalls: Array<{ frequencies: number[] }> = [];
    const originalAudioContext = (window as unknown as { AudioContext?: unknown }).AudioContext;
    class FakeAudioContext {
      currentTime = 0;
      destination = {};
      constructor() {
        audioCalls.push({ frequencies: [] });
      }
      createOscillator() {
        return {
          type: "sine",
          frequency: {
            setValueAtTime: (freq: number) => {
              audioCalls[audioCalls.length - 1]?.frequencies.push(freq);
            },
          },
          connect: vi.fn(),
          start: vi.fn(),
          stop: vi.fn(),
        };
      }
      createGain() {
        return {
          gain: {
            setValueAtTime: vi.fn(),
            exponentialRampToValueAtTime: vi.fn(),
          },
          connect: vi.fn(),
        };
      }
      close = vi.fn().mockResolvedValue(undefined);
    }
    (window as unknown as { AudioContext?: unknown }).AudioContext = FakeAudioContext;

    try {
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
      });

      const firstRender = renderFocusRoute("/foco");

      const timerSection = await screen.findByRole("region", {
        name: /cronômetro da sessão de estudo/i,
      });

      fireEvent.click(within(timerSection).getByRole("button", { name: /^modo pomodoro$/i }));
      expect(within(timerSection).getByRole("button", { name: /^25\/5 min$/i })).toHaveAttribute(
        "aria-pressed",
        "true",
      );
      expect(within(timerSection).getByText("25:00")).toBeInTheDocument();
      expect(within(timerSection).getByText(/pausas abaixo de 15 min/i)).toBeInTheDocument();

      // Inicia ciclo 1 e navega para /editais e volta sem perder o ciclo
      fireEvent.click(within(timerSection).getByRole("button", { name: /^iniciar$/i }));
      fakeNowMs += 10 * 60_000;
      fireEvent(document, new Event("visibilitychange"));
      expect(await within(timerSection).findByText("15:00")).toBeInTheDocument();

      fireEvent.click(screen.getByRole("link", { name: /^editais$/i }));
      expect(await screen.findByRole("heading", { name: /meus editais e ciclo/i })).toBeInTheDocument();
      fireEvent.click(screen.getByRole("link", { name: /^foco$/i }));

      const resumedSection = await screen.findByRole("region", {
        name: /cronômetro da sessão de estudo/i,
      });
      fakeNowMs += 15 * 60_000;
      fireEvent(document, new Event("visibilitychange"));

      expect(
        await within(resumedSection).findByText(/etapa de foco concluída/i),
      ).toBeInTheDocument();
      expect(document.title).toBe("Pausa pronta · Teoria do Crime — AprovaFlow");
      expect(audioCalls).toHaveLength(1);
      expect(within(resumedSection).getByText(/00:25:00/)).toBeInTheDocument();

      // Inicia pausa de 5 min -> não soma no foco líquido
      fireEvent.click(within(resumedSection).getByRole("button", { name: /iniciar pausa \(5 min\)/i }));
      fakeNowMs += 3 * 60_000;
      fireEvent(document, new Event("visibilitychange"));
      expect(await within(resumedSection).findByText("02:00")).toBeInTheDocument();
      expect(document.title).toBe("Pausa 02:00 · AprovaFlow");

      fakeNowMs += 2 * 60_000;
      fireEvent(document, new Event("visibilitychange"));
      expect(await within(resumedSection).findByText(/pausa concluída/i)).toBeInTheDocument();
      expect(audioCalls).toHaveLength(2);
      expect(within(resumedSection).getByText(/00:25:00/)).toBeInTheDocument();

      // Silencia áudio antes do ciclo 2
      fireEvent.click(within(resumedSection).getByRole("button", { name: /som ligado/i }));
      expect(within(resumedSection).getByRole("button", { name: /som mudo/i })).toHaveAttribute(
        "aria-pressed",
        "false",
      );

      fireEvent.click(within(resumedSection).getByRole("button", { name: /iniciar próximo foco/i }));
      fakeNowMs += 25 * 60_000;
      fireEvent(document, new Event("visibilitychange"));
      expect(await within(resumedSection).findByText(/00:50:00/)).toBeInTheDocument();
      // Mudo não dispara novo áudio
      expect(audioCalls).toHaveLength(2);

      // Finaliza e registra exatamente os 50 min líquidos (3000s), ignorando a pausa de 5 min
      fireEvent.click(within(resumedSection).getByRole("button", { name: /^finalizar$/i }));
      const dialog = await screen.findByRole("dialog", { name: /registrar sessão de estudo/i });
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
        topicId: "top-1",
        durationSeconds: 3000,
        questionsAttempted: 20,
        questionsCorrect: 16,
      });

      // Preferências de Pomodoro + som mudo persistem por estudante e isolam outro usuário
      firstRender.unmount();
      createFocusBackendMock({
        user: {
          id: "22222222-2222-2222-2222-222222222222",
          name: "Outro Estudante",
          email: "outro@example.com",
        },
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
      });
      const secondStudentRender = renderFocusRoute("/foco");
      const otherSection = await screen.findByRole("region", {
        name: /cronômetro da sessão de estudo/i,
      });
      expect(within(otherSection).getByRole("button", { name: /^modo livre$/i })).toHaveAttribute(
        "aria-pressed",
        "true",
      );
      secondStudentRender.unmount();

      createFocusBackendMock({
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
      });
      renderFocusRoute("/foco");
      const reloadedSection = await screen.findByRole("region", {
        name: /cronômetro da sessão de estudo/i,
      });
      expect(within(reloadedSection).getByRole("button", { name: /^modo pomodoro$/i })).toHaveAttribute(
        "aria-pressed",
        "true",
      );
      expect(within(reloadedSection).getByRole("button", { name: /som mudo/i })).toBeInTheDocument();
    } finally {
      (window as unknown as { AudioContext?: unknown }).AudioContext = originalAudioContext;
    }
  }, 15000);

  it("valida Pomodoro personalizado 50/10 e 30/5, alerta aos 60 min contínuos e reinicia bloco após pausa longa de 15 min", async () => {
    let fakeNowMs = Date.parse("2026-12-30T16:00:00.000Z");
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
    });

    renderFocusRoute("/foco");
    const timerSection = await screen.findByRole("region", {
      name: /cronômetro da sessão de estudo/i,
    });

    fireEvent.click(within(timerSection).getByRole("button", { name: /^modo pomodoro$/i }));
    fireEvent.click(within(timerSection).getByRole("button", { name: /^50\/10 min$/i }));
    expect(within(timerSection).getByText("50:00")).toBeInTheDocument();

    fireEvent.click(within(timerSection).getByRole("button", { name: /^personalizado$/i }));
    const focusInput = within(timerSection).getByLabelText(/foco \(min\)/i);
    const breakInput = within(timerSection).getByLabelText(/pausa \(min\)/i);

    fireEvent.change(focusInput, { target: { value: "130" } });
    expect(within(timerSection).getByRole("alert")).toHaveTextContent(/entre 1 e 120 minutos/i);
    expect(within(timerSection).getByRole("button", { name: /^iniciar$/i })).toBeDisabled();

    fireEvent.change(focusInput, { target: { value: "65" } });
    fireEvent.change(breakInput, { target: { value: "5" } });
    expect(
      within(timerSection).getByRole("status", { name: /orientação de pausa e fadiga/i }),
    ).toHaveTextContent(/65 min/i);

    fireEvent.change(focusInput, { target: { value: "30" } });
    fireEvent.change(breakInput, { target: { value: "5" } });
    expect(within(timerSection).getByText("30:00")).toBeInTheDocument();
    expect(within(timerSection).getByRole("button", { name: /^iniciar$/i })).toBeEnabled();

    // Etapa 1 de 30 min -> atinge 30 / 60 min contínuos
    fireEvent.click(within(timerSection).getByRole("button", { name: /^iniciar$/i }));
    fakeNowMs += 30 * 60_000;
    fireEvent(document, new Event("visibilitychange"));
    expect(await within(timerSection).findByText(/30 \/ 60 min/i)).toBeInTheDocument();

    // Avança direto para Etapa 2 sem pausa de 15 min -> soma 60 / 60 min contínuos e dispara orientação de fadiga
    fireEvent.click(within(timerSection).getByRole("button", { name: /^próximo foco$/i }));
    fakeNowMs += 30 * 60_000;
    fireEvent(document, new Event("visibilitychange"));

    const fatigueWarning = await within(timerSection).findByRole("status", {
      name: /orientação de pausa e fadiga/i,
    });
    expect(fatigueWarning).toHaveTextContent(/60 min/i);
    expect(fatigueWarning).toHaveTextContent(/15 min/i);

    // Se iniciar pausa longa (15 min) e encerrar cedo com 5 min, NÃO exibe alerta de reinício e mantém 60 / 60 min
    fireEvent.click(within(timerSection).getByRole("button", { name: /iniciar pausa longa \(15 min\)/i }));
    fakeNowMs += 5 * 60_000;
    fireEvent(document, new Event("visibilitychange"));
    fireEvent.click(within(timerSection).getByRole("button", { name: /encerrar pausa/i }));
    expect(
      within(timerSection).queryByText(/foco contínuo do termômetro de fadiga reiniciado/i),
    ).not.toBeInTheDocument();
    expect(within(timerSection).getByText(/60 \/ 60 min/i)).toBeInTheDocument();

    // Retoma foco rápido (1 min não altera se já finalizou), pausa e inicia pausa longa completa de 15 min -> zera contador
    fireEvent.click(within(timerSection).getByRole("button", { name: /iniciar próximo foco/i }));
    fireEvent.click(within(timerSection).getByRole("button", { name: /iniciar pausa longa \(15 min\)/i }));
    fakeNowMs += 15 * 60_000;
    fireEvent(document, new Event("visibilitychange"));

    expect(
      await within(timerSection).findByText(/foco contínuo do termômetro de fadiga reiniciado/i),
    ).toBeInTheDocument();
    expect(within(timerSection).getByText(/0 \/ 60 min/i)).toBeInTheDocument();
    expect(within(timerSection).getByText(/01:00:00/)).toBeInTheDocument();

    fireEvent.click(within(timerSection).getByRole("button", { name: /^finalizar$/i }));
    const dialog = await screen.findByRole("dialog", { name: /registrar sessão de estudo/i });
    fireEvent.click(within(dialog).getByRole("button", { name: /registrar sessão/i }));

    await waitFor(() => {
      expect(backend.sessionPosts).toHaveLength(1);
    });
    expect(backend.sessionPosts[0].durationSeconds).toBe(3600);
  }, 15000);

  it("ativa Modo Zen ocultando barra lateral e permite Pausar/Retomar com tecla Espaço", async () => {
    createFocusBackendMock({
      plans: [
        {
          id: "plan-pf",
          name: "PF Agente",
          description: null,
          examDate: null,
          active: true,
          createdAt: "2026-12-26T12:00:00Z",
          updatedAt: "2026-12-26T12:00:00Z",
        },
      ],
      subjectsByPlan: {
        "plan-pf": [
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
        ],
      },
      topicsBySubject: {
        "sub-penal": [
          {
            id: "top-crime",
            subjectId: "sub-penal",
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

    renderFocusRoute("/foco");
    const timerSection = await screen.findByRole("region", {
      name: /cronômetro da sessão de estudo/i,
    });

    // Ativa Modo Zen -> oculta seleção lateral de tópicos e marca botão ativo
    const zenButton = within(timerSection).getByRole("button", { name: /modo zen/i });
    expect(zenButton).toHaveAttribute("aria-pressed", "false");
    fireEvent.click(zenButton);
    expect(zenButton).toHaveAttribute("aria-pressed", "true");
    expect(
      screen.queryByRole("region", { name: /seleção de tópico para estudo/i }),
    ).not.toBeInTheDocument();

    // Inicia sessão e alterna Pause/Retomar usando tecla Espaço
    fireEvent.click(within(timerSection).getByRole("button", { name: /^iniciar$/i }));
    expect(within(timerSection).getByRole("button", { name: /^pausar$/i })).toBeInTheDocument();

    fireEvent.keyDown(window, { key: " ", code: "Space" });
    expect(within(timerSection).getByRole("button", { name: /^retomar$/i })).toBeInTheDocument();

    fireEvent.keyDown(window, { key: " ", code: "Space" });
    expect(within(timerSection).getByRole("button", { name: /^pausar$/i })).toBeInTheDocument();

    // Desativa Modo Zen
    fireEvent.click(within(timerSection).getByRole("button", { name: /sair do modo zen/i }));
    expect(
      await screen.findByRole("region", { name: /seleção de tópico para estudo/i }),
    ).toBeInTheDocument();
  }, 15000);

  it("permite anotar erro ou pegadinha opcional no Caderno de Erros ao salvar sessão no Foco", async () => {
    const backend = createFocusBackendMock({
      plans: [
        {
          id: "plan-pf",
          name: "PF Agente",
          description: null,
          examDate: null,
          active: true,
          createdAt: "2026-12-26T12:00:00Z",
          updatedAt: "2026-12-26T12:00:00Z",
        },
      ],
      subjectsByPlan: {
        "plan-pf": [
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
        ],
      },
      topicsBySubject: {
        "sub-penal": [
          {
            id: "top-crime",
            subjectId: "sub-penal",
            name: "Teoria do Crime",
            externalQuestionsUrl: "https://www.tecconcursos.com.br/s/Q99",
            completed: false,
            sortOrder: 0,
            createdAt: "2026-12-26T12:00:00Z",
            updatedAt: "2026-12-26T12:00:00Z",
          },
        ],
      },
    });

    renderFocusRoute("/foco");

    fireEvent.click(await screen.findByRole("button", { name: /^iniciar$/i }));
    fireEvent.click(screen.getByRole("button", { name: /finalizar/i }));

    const dialog = await screen.findByRole("dialog", { name: /registrar sessão de estudo/i });
    const noteSummaryInput = within(dialog).getByLabelText(/anotar erro ou pegadinha/i);
    fireEvent.change(noteSummaryInput, {
      target: { value: "Não confundir dolo eventual com culpa consciente" },
    });
    fireEvent.change(within(dialog).getByLabelText(/detalhes do erro/i), {
      target: { value: "Assunção do risco vs previsão sem aceitação." },
    });

    fireEvent.click(within(dialog).getByRole("button", { name: /registrar sessão$/i }));

    await waitFor(() => {
      expect(backend.sessionPosts).toHaveLength(1);
      expect(backend.errorNotePosts).toHaveLength(1);
    });
    expect(backend.errorNotePosts[0]).toEqual({
      topicId: "top-crime",
      body: {
        summary: "Não confundir dolo eventual com culpa consciente",
        details: "Assunção do risco vs previsão sem aceitação.",
        questionUrl: "https://www.tecconcursos.com.br/s/Q99",
      },
    });
  }, 15000);

  it("permite registrar estudo manual/retroativo sem rodar o cronômetro com duração em horas/minutos", async () => {
    const backend = createFocusBackendMock({
      plans: [
        {
          id: "plan-pf",
          name: "PF Agente",
          description: null,
          examDate: null,
          active: true,
          createdAt: "2026-12-26T12:00:00Z",
          updatedAt: "2026-12-26T12:00:00Z",
        },
      ],
      subjectsByPlan: {
        "plan-pf": [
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
        ],
      },
      topicsBySubject: {
        "sub-penal": [
          {
            id: "top-crime",
            subjectId: "sub-penal",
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

    renderFocusRoute("/foco");

    fireEvent.click(await screen.findByRole("button", { name: /registrar estudo manual/i }));

    const dialog = await screen.findByRole("dialog", { name: /registrar estudo manual/i });
    fireEvent.change(within(dialog).getByLabelText(/^data$/i), {
      target: { value: "2026-12-27" },
    });
    fireEvent.change(within(dialog).getByLabelText(/hora de início/i), {
      target: { value: "14:00" },
    });
    fireEvent.change(within(dialog).getByLabelText(/^horas$/i), {
      target: { value: "1" },
    });
    fireEvent.change(within(dialog).getByLabelText(/^minutos$/i), {
      target: { value: "30" },
    });
    fireEvent.change(within(dialog).getByLabelText(/questões resolvidas/i), {
      target: { value: "20" },
    });
    fireEvent.change(within(dialog).getByLabelText(/^acertos$/i), {
      target: { value: "18" },
    });

    fireEvent.click(within(dialog).getByRole("button", { name: /salvar estudo manual/i }));

    await waitFor(() => {
      expect(backend.sessionPosts).toHaveLength(1);
    });
    expect(backend.sessionPosts[0]).toMatchObject({
      topicId: "top-crime",
      durationSeconds: 5400,
      questionsAttempted: 20,
      questionsCorrect: 18,
    });
    expect(String(backend.sessionPosts[0].startedAt)).toContain("2026-12-27");
  }, 15000);
});
