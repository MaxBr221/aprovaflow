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
  currentStreakDays: 3,
  lastStudyDate: "2026-12-26",
  createdAt: "2026-12-26T12:00:00Z",
};

interface MockPlan {
  id: string;
  name: string;
  description: string | null;
  examDate: string | null;
  active: boolean;
  createdAt: string;
  updatedAt: string;
}

interface MockSubject {
  id: string;
  planId: string;
  name: string;
  colorHex: string;
  weight: number;
  cycleOrder: number;
  createdAt: string;
  updatedAt: string;
}

interface MockTopic {
  id: string;
  subjectId: string;
  name: string;
  externalQuestionsUrl: string | null;
  completed: boolean;
  sortOrder: number;
  createdAt: string;
  updatedAt: string;
}

function createMockPlansBackend(initial?: {
  plans?: MockPlan[];
  subjects?: MockSubject[];
  topics?: MockTopic[];
  planType?: "FREE" | "PRO";
  emailVerified?: boolean;
  aiConfigured?: boolean;
  extractionRemaining?: number;
}) {
  const plans: MockPlan[] = [...(initial?.plans ?? [])];
  const subjects: MockSubject[] = [...(initial?.subjects ?? [])];
  const topics: MockTopic[] = [...(initial?.topics ?? [])];
  const errorNotes: Array<{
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
  }> = [];
  const planType = initial?.planType ?? "PRO";
  const emailVerified = initial?.emailVerified ?? true;
  const aiConfigured = initial?.aiConfigured ?? true;
  const extractionLimit = planType === "PRO" ? 20 : 1;
  let extractionRemaining = initial?.extractionRemaining ?? extractionLimit;
  const requests: Array<{ method: string; url: string; body: unknown }> = [];
  let seq = 1;

  const nextId = (prefix: string) => `${prefix}-gen-${seq++}`;
  const nowIso = () => "2026-12-28T16:20:00Z";

  const adapter: AxiosAdapter = async (config: InternalAxiosRequestConfig) => {
    const method = (config.method ?? "get").toUpperCase();
    const url = config.url ?? "";
    const body = typeof config.data === "string" ? JSON.parse(config.data) : config.data;
    requests.push({ method, url, body });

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
      const used = Math.max(0, extractionLimit - extractionRemaining);
      return reply(200, {
        planType,
        emailVerified,
        aiConfigured,
        usageMonth: "2026-12",
        resetsAt: "2027-01-01T00:00:00Z",
        modelTier: planType === "PRO" ? "STANDARD" : "ECONOMIC",
        modelName: planType === "PRO" ? "gemini-3.8-flash" : "gemini-3.5-flash-lite",
        editalExtraction: {
          used,
          limit: extractionLimit,
          remaining: extractionRemaining,
        },
        analysis: {
          used: 0,
          limit: planType === "PRO" ? 60 : 3,
          remaining: planType === "PRO" ? 60 : 3,
        },
      });
    }

    if (method === "POST" && url === "/api/v1/plans/ai-extract") {
      const isMultipart = body instanceof FormData;
      extractionRemaining = Math.max(0, extractionRemaining - 1);
      return reply(200, {
        usageLogId: "log-ai-1",
        modelTier: planType === "PRO" ? "STANDARD" : "ECONOMIC",
        modelName: planType === "PRO" ? "gemini-3.8-flash" : "gemini-3.5-flash-lite",
        sourceType: isMultipart ? "PDF" : "TEXT",
        extractedCharacters: 260,
        suggestedPlanName: isMultipart ? "Edital PDF Polícia Civil" : "TRF — Analista extraído",
        suggestedDescription: "Rascunho gerado por IA",
        suggestedExamDate: "2027-07-18",
        subjects: [
          {
            name: "Língua Portuguesa",
            colorHex: "#2563EB",
            weight: 3,
            topics: ["Interpretação de Textos", "Crase"],
          },
          {
            name: "Direito Administrativo",
            colorHex: "#7C3AED",
            weight: 2,
            topics: ["Atos Administrativos"],
          },
        ],
      });
    }

    if (method === "POST" && url === "/api/v1/plans/import") {
      const payload = body as {
        name: string;
        description: string | null;
        examDate: string | null;
        activate: boolean;
        subjects: Array<{
          name: string;
          colorHex: string;
          weight: number;
          topics: Array<{ name: string; externalQuestionsUrl: string | null }>;
        }>;
      };
      if (payload.activate) {
        plans.forEach((p) => {
          p.active = false;
        });
      }
      const createdPlan: MockPlan = {
        id: nextId("plan"),
        name: payload.name.trim(),
        description: payload.description?.trim() || null,
        examDate: payload.examDate || null,
        active: payload.activate || plans.every((p) => !p.active),
        createdAt: nowIso(),
        updatedAt: nowIso(),
      };
      plans.push(createdPlan);
      let importedTopicsCount = 0;
      payload.subjects.forEach((subjectItem, sIdx) => {
        const subId = nextId("sub");
        subjects.push({
          id: subId,
          planId: createdPlan.id,
          name: subjectItem.name.trim(),
          colorHex: subjectItem.colorHex,
          weight: subjectItem.weight,
          cycleOrder: sIdx,
          createdAt: nowIso(),
          updatedAt: nowIso(),
        });
        subjectItem.topics.forEach((topicItem, tIdx) => {
          importedTopicsCount++;
          topics.push({
            id: nextId("top"),
            subjectId: subId,
            name: topicItem.name.trim(),
            externalQuestionsUrl: topicItem.externalQuestionsUrl,
            completed: false,
            sortOrder: tIdx,
            createdAt: nowIso(),
            updatedAt: nowIso(),
          });
        });
      });
      return reply(201, {
        plan: createdPlan,
        subjectsCount: payload.subjects.length,
        topicsCount: importedTopicsCount,
      });
    }

    if (method === "GET" && url === "/api/v1/users/me/entitlements") {
      return reply(200, {
        planType,
        maxPlans: planType === "FREE" ? 1 : null,
        currentPlansCount: plans.length,
        canCreateMorePlans: planType === "PRO" || plans.length < 1,
        sessionHistoryDays: planType === "FREE" ? 7 : null,
        allowedAnalyticsRanges:
          planType === "FREE" ? ["week"] : ["week", "month", "quarter", "year"],
      });
    }

    if (method === "POST" && url === "/api/v1/billing/checkout") {
      return reply(201, {
        sessionId: "cs_test_editais",
        checkoutUrl: "https://checkout.stripe.com/c/pay/cs_test_editais",
      });
    }

    if (method === "GET" && url === "/api/v1/plans") {
      const sorted = [...plans].sort((a, b) => Number(b.active) - Number(a.active));
      return reply(200, sorted);
    }

    if (method === "POST" && url === "/api/v1/plans") {
      const payload = body as { name: string; description?: string | null; examDate?: string | null };
      const plan: MockPlan = {
        id: nextId("plan"),
        name: payload.name.trim(),
        description: payload.description?.trim() || null,
        examDate: payload.examDate || null,
        active: plans.every((p) => !p.active),
        createdAt: nowIso(),
        updatedAt: nowIso(),
      };
      plans.push(plan);
      return reply(201, plan);
    }

    if (method === "POST" && url === "/api/v1/plans/merge") {
      const payload = body as {
        sourcePlanIds: string[];
        name: string;
        description?: string | null;
        activate: boolean;
      };
      if (payload.activate) {
        plans.forEach((p) => {
          p.active = false;
        });
      }
      const mergedPlan: MockPlan = {
        id: nextId("plan"),
        name: payload.name.trim(),
        description: payload.description?.trim() || null,
        examDate: null,
        active: payload.activate || plans.every((p) => !p.active),
        createdAt: nowIso(),
        updatedAt: nowIso(),
      };
      plans.push(mergedPlan);

      const mergedSubject: MockSubject = {
        id: nextId("sub"),
        planId: mergedPlan.id,
        name: "Língua Portuguesa",
        colorHex: "#2563EB",
        weight: 3,
        cycleOrder: 0,
        createdAt: nowIso(),
        updatedAt: nowIso(),
      };
      subjects.push(mergedSubject);

      return reply(201, {
        plan: mergedPlan,
        sourcePlansCount: payload.sourcePlanIds.length,
        mergedSubjectsCount: 3,
        mergedTopicsCount: 5,
        deduplicatedSubjectsCount: 1,
        deduplicatedTopicsCount: 1,
      });
    }

    const templateMatch = url.match(/^\/api\/v1\/plans\/templates\/([A-Za-z]+)$/);
    if (method === "POST" && templateMatch) {
      const type = templateMatch[1].toUpperCase();
      const planId = nextId("plan");
      const planNamesByTemplate: Record<string, string> = {
        POLICIAL: "Carreira Policial — Base Nacional",
        TRIBUNAIS: "Tribunais — Técnico e Analista",
        ADMINISTRATIVO: "Carreiras Administrativas — Base Geral",
        INSS: "INSS — Técnico do Seguro Social",
        BANCOS: "Carreiras Bancárias — BB e Caixa",
        FISCAL: "Carreiras Fiscais — Auditor e Analista",
        OAB: "Exame de Ordem — OAB 1ª Fase",
        ENEM: "ENEM — Preparação Completa",
      };
      const plan: MockPlan = {
        id: planId,
        name: planNamesByTemplate[type] ?? `Edital ${type}`,
        description: `Template ${type}`,
        examDate: null,
        active: plans.every((p) => !p.active),
        createdAt: nowIso(),
        updatedAt: nowIso(),
      };
      plans.push(plan);

      const subId = nextId("sub");
      subjects.push({
        id: subId,
        planId,
        name: "Direito Constitucional",
        colorHex: "#7C3AED",
        weight: 3,
        cycleOrder: 0,
        createdAt: nowIso(),
        updatedAt: nowIso(),
      });
      topics.push({
        id: nextId("top"),
        subjectId: subId,
        name: "Direitos e Garantias Fundamentais",
        externalQuestionsUrl: null,
        completed: false,
        sortOrder: 0,
        createdAt: nowIso(),
        updatedAt: nowIso(),
      });
      return reply(201, plan);
    }

    if (method === "POST" && url === "/api/v1/plans/merge") {
      const payload = body as {
        sourcePlanIds: string[];
        name: string;
        description?: string | null;
        activate: boolean;
      };
      if (payload.activate) {
        plans.forEach((p) => {
          p.active = false;
        });
      }
      const mergedPlan: MockPlan = {
        id: nextId("plan"),
        name: payload.name.trim(),
        description: payload.description?.trim() || null,
        examDate: null,
        active: payload.activate || plans.every((p) => !p.active),
        createdAt: nowIso(),
        updatedAt: nowIso(),
      };
      plans.push(mergedPlan);

      const mergedSubject: MockSubject = {
        id: nextId("sub"),
        planId: mergedPlan.id,
        name: "Língua Portuguesa",
        colorHex: "#2563EB",
        weight: 3,
        cycleOrder: 0,
        createdAt: nowIso(),
        updatedAt: nowIso(),
      };
      subjects.push(mergedSubject);

      return reply(201, {
        plan: mergedPlan,
        sourcePlansCount: payload.sourcePlanIds.length,
        mergedSubjectsCount: 3,
        mergedTopicsCount: 5,
        deduplicatedSubjectsCount: 1,
        deduplicatedTopicsCount: 1,
      });
    }

    const activateMatch = url.match(/^\/api\/v1\/plans\/([^/]+)\/activate$/);
    if (method === "PATCH" && activateMatch) {
      const planId = activateMatch[1];
      for (const p of plans) {
        p.active = p.id === planId;
      }
      const target = plans.find((p) => p.id === planId);
      return target ? reply(200, target) : reply(404, { detail: "Edital não encontrado." });
    }

    const planMatch = url.match(/^\/api\/v1\/plans\/([^/]+)$/);
    if (planMatch) {
      const planId = planMatch[1];
      const idx = plans.findIndex((p) => p.id === planId);
      if (idx < 0) {
        return reply(404, { detail: "Edital não encontrado." });
      }
      if (method === "PUT") {
        const payload = body as { name: string; description?: string | null; examDate?: string | null };
        plans[idx] = {
          ...plans[idx],
          name: payload.name.trim(),
          description: payload.description?.trim() || null,
          examDate: payload.examDate || null,
          updatedAt: nowIso(),
        };
        return reply(200, plans[idx]);
      }
      if (method === "DELETE") {
        plans.splice(idx, 1);
        return reply(204, null);
      }
    }

    const subjectsCollectionMatch = url.match(/^\/api\/v1\/plans\/([^/]+)\/subjects$/);
    if (subjectsCollectionMatch) {
      const planId = subjectsCollectionMatch[1];
      if (method === "GET") {
        return reply(
          200,
          subjects
            .filter((s) => s.planId === planId)
            .sort((a, b) => a.cycleOrder - b.cycleOrder),
        );
      }
      if (method === "POST") {
        const payload = body as { name: string; colorHex: string; weight: number };
        const existing = subjects.filter((s) => s.planId === planId);
        const created: MockSubject = {
          id: nextId("sub"),
          planId,
          name: payload.name.trim(),
          colorHex: payload.colorHex.toUpperCase(),
          weight: payload.weight,
          cycleOrder: existing.length,
          createdAt: nowIso(),
          updatedAt: nowIso(),
        };
        subjects.push(created);
        return reply(201, created);
      }
    }

    const subjectsReorderMatch = url.match(/^\/api\/v1\/plans\/([^/]+)\/subjects\/reorder$/);
    if (method === "PATCH" && subjectsReorderMatch) {
      const planId = subjectsReorderMatch[1];
      const payload = body as { subjectIds: string[] };
      payload.subjectIds.forEach((subjectId, index) => {
        const item = subjects.find((s) => s.planId === planId && s.id === subjectId);
        if (item) {
          item.cycleOrder = index;
          item.updatedAt = nowIso();
        }
      });
      return reply(
        200,
        subjects
          .filter((s) => s.planId === planId)
          .sort((a, b) => a.cycleOrder - b.cycleOrder),
      );
    }

    const subjectItemMatch = url.match(/^\/api\/v1\/plans\/([^/]+)\/subjects\/([^/]+)$/);
    if (subjectItemMatch) {
      const [, planId, subjectId] = subjectItemMatch;
      const idx = subjects.findIndex((s) => s.planId === planId && s.id === subjectId);
      if (idx < 0) {
        return reply(404, { detail: "Matéria não encontrada." });
      }
      if (method === "PUT") {
        const payload = body as { name: string; colorHex: string; weight: number };
        subjects[idx] = {
          ...subjects[idx],
          name: payload.name.trim(),
          colorHex: payload.colorHex.toUpperCase(),
          weight: payload.weight,
          updatedAt: nowIso(),
        };
        return reply(200, subjects[idx]);
      }
      if (method === "DELETE") {
        subjects.splice(idx, 1);
        subjects
          .filter((s) => s.planId === planId)
          .sort((a, b) => a.cycleOrder - b.cycleOrder)
          .forEach((s, index) => {
            s.cycleOrder = index;
          });
        return reply(204, null);
      }
    }

    const topicsCollectionMatch = url.match(/^\/api\/v1\/subjects\/([^/]+)\/topics$/);
    if (topicsCollectionMatch) {
      const subjectId = topicsCollectionMatch[1];
      if (method === "GET") {
        return reply(
          200,
          topics
            .filter((t) => t.subjectId === subjectId)
            .sort((a, b) => a.sortOrder - b.sortOrder),
        );
      }
      if (method === "POST") {
        const payload = body as { name: string; externalQuestionsUrl?: string | null };
        const existing = topics.filter((t) => t.subjectId === subjectId);
        const created: MockTopic = {
          id: nextId("top"),
          subjectId,
          name: payload.name.trim(),
          externalQuestionsUrl: payload.externalQuestionsUrl?.trim() || null,
          completed: false,
          sortOrder: existing.length,
          createdAt: nowIso(),
          updatedAt: nowIso(),
        };
        topics.push(created);
        return reply(201, created);
      }
    }

    const topicsBulkMatch = url.match(/^\/api\/v1\/subjects\/([^/]+)\/topics\/bulk$/);
    if (method === "POST" && topicsBulkMatch) {
      const subjectId = topicsBulkMatch[1];
      const payload = body as { rawText: string };
      const lines = payload.rawText
        .split(/\r\n|\r|\n/)
        .map((line) => line.trim())
        .filter((line) => line.length > 0);
      if (lines.length === 0) {
        return reply(422, { detail: "Informe ao menos um tópico válido." });
      }
      const existingCount = topics.filter((t) => t.subjectId === subjectId).length;
      const createdList: MockTopic[] = lines.map((line, index) => ({
        id: nextId("top"),
        subjectId,
        name: line,
        externalQuestionsUrl: null,
        completed: false,
        sortOrder: existingCount + index,
        createdAt: nowIso(),
        updatedAt: nowIso(),
      }));
      topics.push(...createdList);
      return reply(201, createdList);
    }

    const topicToggleMatch = url.match(
      /^\/api\/v1\/subjects\/([^/]+)\/topics\/([^/]+)\/toggle-complete$/,
    );
    if (method === "PATCH" && topicToggleMatch) {
      const [, subjectId, topicId] = topicToggleMatch;
      const target = topics.find((t) => t.subjectId === subjectId && t.id === topicId);
      if (!target) {
        return reply(404, { detail: "Tópico não encontrado." });
      }
      target.completed = !target.completed;
      target.updatedAt = nowIso();
      return reply(200, target);
    }

    const topicItemMatch = url.match(/^\/api\/v1\/subjects\/([^/]+)\/topics\/([^/]+)$/);
    if (topicItemMatch) {
      const [, subjectId, topicId] = topicItemMatch;
      const idx = topics.findIndex((t) => t.subjectId === subjectId && t.id === topicId);
      if (idx < 0) {
        return reply(404, { detail: "Tópico não encontrado." });
      }
      if (method === "PUT") {
        const payload = body as { name: string; externalQuestionsUrl?: string | null };
        topics[idx] = {
          ...topics[idx],
          name: payload.name.trim(),
          externalQuestionsUrl: payload.externalQuestionsUrl?.trim() || null,
          updatedAt: nowIso(),
        };
        return reply(200, topics[idx]);
      }
      if (method === "DELETE") {
        topics.splice(idx, 1);
        topics
          .filter((t) => t.subjectId === subjectId)
          .sort((a, b) => a.sortOrder - b.sortOrder)
          .forEach((t, index) => {
            t.sortOrder = index;
          });
      return reply(204, null);
      }
    }

    const topicErrorNotesMatch = url.match(/^\/api\/v1\/topics\/([^/]+)\/error-notes$/);
    if (topicErrorNotesMatch) {
      const topicId = topicErrorNotesMatch[1];
      if (method === "GET") {
        return reply(200, errorNotes.filter((n) => n.topicId === topicId));
      }
      if (method === "POST") {
        const payload = body as { summary: string; details?: string | null; questionUrl?: string | null };
        const created = {
          id: nextId("err"),
          topicId,
          topicName: null,
          subjectId: null,
          subjectName: null,
          subjectColorHex: null,
          summary: payload.summary,
          details: payload.details ?? null,
          questionUrl: payload.questionUrl ?? null,
          resolved: false,
          resolvedAt: null,
          createdAt: nowIso(),
          updatedAt: nowIso(),
        };
        errorNotes.unshift(created);
        return reply(201, created);
      }
    }

    if (method === "GET" && url === "/api/v1/error-notes") {
      const maxNotes = planType === "PRO" ? null : 10;
      return reply(200, {
        items: errorNotes,
        totalCount: errorNotes.length,
        pendingCount: errorNotes.filter((n) => !n.resolved).length,
        maxNotes,
        canCreateMore: maxNotes === null || errorNotes.length < maxNotes,
      });
    }

    const errorNoteItemMatch = url.match(/^\/api\/v1\/error-notes\/([^/]+)$/);
    if (method === "DELETE" && errorNoteItemMatch) {
      const noteId = errorNoteItemMatch[1];
      const idx = errorNotes.findIndex((n) => n.id === noteId);
      if (idx >= 0) {
        errorNotes.splice(idx, 1);
      }
      return reply(204, null);
    }

    return reply(404, { detail: `Rota não mapeada: ${method} ${url}` });
  };

  apiClient.defaults.adapter = adapter;
  return { plans, subjects, topics, requests };
}

function renderEditaisPage() {
  setStoredAccessToken("valid-jwt");
  return render(
    <MemoryRouter initialEntries={["/editais"]}>
      <AuthProvider googleClientId="test-client-id">
        <App />
      </AuthProvider>
    </MemoryRouter>,
  );
}

describe("Tela Meus Editais e Ciclo (EDT-06)", () => {
  beforeEach(() => {
    localStorage.clear();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it("exibe estado vazio com criação por template em 1 clique e CRUD completo de editais", async () => {
    const backend = createMockPlansBackend();
    renderEditaisPage();

    expect(
      await screen.findByRole("heading", { name: /meus editais e ciclo/i }),
    ).toBeInTheDocument();
    expect(await screen.findByText(/você ainda não possui editais cadastrados/i)).toBeInTheDocument();

    // 1. Cria edital por template em 1 clique (POLICIAL) e já carrega matérias e tópicos
    fireEvent.click(screen.getByRole("button", { name: /template policial/i }));

    expect(
      await screen.findByRole("heading", { name: /carreira policial — base nacional/i }),
    ).toBeInTheDocument();
    expect(await screen.findByText("Direito Constitucional")).toBeInTheDocument();
    expect(await screen.findByText("Direitos e Garantias Fundamentais")).toBeInTheDocument();
    expect(backend.requests.some((r) => r.method === "POST" && r.url === "/api/v1/plans/templates/POLICIAL")).toBe(true);

    // 2. Cria segundo edital manualmente
    fireEvent.click(screen.getByRole("button", { name: /novo edital/i }));
    fireEvent.change(screen.getByLabelText(/nome do edital/i), {
      target: { value: "PRF - Agente" },
    });
    fireEvent.change(screen.getByLabelText(/descrição do edital/i), {
      target: { value: "Foco em Física e Trânsito" },
    });
    fireEvent.click(screen.getByRole("button", { name: /criar edital/i }));

    expect(await screen.findByRole("heading", { name: /prf - agente/i })).toBeInTheDocument();

    // 3. Ativa o segundo edital e edita seu nome
    fireEvent.click(screen.getByRole("button", { name: /ativar edital/i }));
    expect(await screen.findByText(/edital ativo/i)).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /editar edital/i }));
    fireEvent.change(screen.getByLabelText(/nome do edital/i), {
      target: { value: "PRF 2027" },
    });
    fireEvent.click(screen.getByRole("button", { name: /salvar edital/i }));

    expect(await screen.findByRole("heading", { name: /prf 2027/i })).toBeInTheDocument();

    // 4. Confirmação inline em 2 cliques para excluir o edital
    fireEvent.click(screen.getByRole("button", { name: /excluir edital/i }));
    const confirmZone = await screen.findByRole("group", { name: /confirmar exclusão do edital/i });
    fireEvent.click(within(confirmZone).getByRole("button", { name: /confirmar exclusão/i }));

    await waitFor(() => {
      expect(screen.queryByRole("heading", { name: /prf 2027/i })).not.toBeInTheDocument();
    });
    expect(
      screen.getByRole("heading", { name: /carreira policial — base nacional/i }),
    ).toBeInTheDocument();
  }, 15000);

  it("gerencia matérias com cor, peso 1-3, reordenação do ciclo e exclusão inline", async () => {
    const backend = createMockPlansBackend({
      plans: [
        {
          id: "plan-1",
          name: "Polícia Federal",
          description: "Agente",
          examDate: null,
          active: true,
          createdAt: "2026-12-28T16:00:00Z",
          updatedAt: "2026-12-28T16:00:00Z",
        },
      ],
      subjects: [
        {
          id: "sub-1",
          planId: "plan-1",
          name: "Língua Portuguesa",
          colorHex: "#2563EB",
          weight: 3,
          cycleOrder: 0,
          createdAt: "2026-12-28T16:00:00Z",
          updatedAt: "2026-12-28T16:00:00Z",
        },
      ],
    });

    renderEditaisPage();

    expect(await screen.findByText("Língua Portuguesa")).toBeInTheDocument();

    // 1. Adiciona matéria escolhendo cor e peso
    fireEvent.click(screen.getByRole("button", { name: /nova matéria/i }));
    fireEvent.change(screen.getByLabelText(/nome da matéria/i), {
      target: { value: "Direito Penal" },
    });
    fireEvent.change(screen.getByLabelText(/cor da matéria/i), {
      target: { value: "#dc2626" },
    });
    fireEvent.change(screen.getByLabelText(/peso da matéria/i), {
      target: { value: "2" },
    });
    fireEvent.click(screen.getByRole("button", { name: /adicionar matéria/i }));

    expect(await screen.findByText("Direito Penal")).toBeInTheDocument();
    expect(screen.getByText(/peso 2/i)).toBeInTheDocument();

    // 2. Move "Direito Penal" para cima no ciclo chamando PATCH /reorder
    fireEvent.click(screen.getByRole("button", { name: /mover direito penal para cima/i }));
    await waitFor(() => {
      const reorderCall = backend.requests.find(
        (r) => r.method === "PATCH" && r.url === "/api/v1/plans/plan-1/subjects/reorder",
      );
      expect(reorderCall).toBeDefined();
      expect((reorderCall?.body as { subjectIds: string[] }).subjectIds[0]).not.toBe("sub-1");
    });

    // 3. Edita a matéria selecionada
    fireEvent.click(screen.getByRole("button", { name: /editar direito penal/i }));
    fireEvent.change(screen.getByLabelText(/nome da matéria/i), {
      target: { value: "Direito Penal Especial" },
    });
    fireEvent.change(screen.getByLabelText(/peso da matéria/i), {
      target: { value: "3" },
    });
    fireEvent.click(screen.getByRole("button", { name: /salvar matéria/i }));

    expect(await screen.findByText("Direito Penal Especial")).toBeInTheDocument();

    // 4. Exclui matéria com confirmação inline
    fireEvent.click(screen.getByRole("button", { name: /excluir direito penal especial/i }));
    const confirmSubjectZone = await screen.findByRole("group", {
      name: /confirmar exclusão da matéria/i,
    });
    fireEvent.click(
      within(confirmSubjectZone).getByRole("button", { name: /confirmar exclusão/i }),
    );

    await waitFor(() => {
      expect(screen.queryByText("Direito Penal Especial")).not.toBeInTheDocument();
    });
    expect(screen.getByText("Língua Portuguesa")).toBeInTheDocument();
  }, 15000);

  it("cadastra tópicos individualmente e em lote, edita link do caderno de questões, alterna conclusão e exclui", async () => {
    const backend = createMockPlansBackend({
      plans: [
        {
          id: "plan-1",
          name: "Tribunais",
          description: null,
          examDate: null,
          active: true,
          createdAt: "2026-12-28T16:00:00Z",
          updatedAt: "2026-12-28T16:00:00Z",
        },
      ],
      subjects: [
        {
          id: "sub-1",
          planId: "plan-1",
          name: "Direito Administrativo",
          colorHex: "#0EA5E9",
          weight: 3,
          cycleOrder: 0,
          createdAt: "2026-12-28T16:00:00Z",
          updatedAt: "2026-12-28T16:00:00Z",
        },
      ],
    });

    renderEditaisPage();

    expect(
      await screen.findByText("Direito Administrativo", {}, { timeout: 4000 }),
    ).toBeInTheDocument();

    // 1. Adiciona tópico individual com link externo do Tec Concursos
    fireEvent.click(screen.getByRole("button", { name: /novo tópico/i }));
    fireEvent.change(screen.getByLabelText(/nome do tópico/i), {
      target: { value: "Atos Administrativos" },
    });
    fireEvent.change(screen.getByLabelText(/link do caderno de questões/i), {
      target: { value: "https://www.tecconcursos.com.br/s/Q12345" },
    });
    fireEvent.click(screen.getByRole("button", { name: /adicionar tópico/i }));

    expect(await screen.findByText("Atos Administrativos")).toBeInTheDocument();
    const externalLink = screen.getByRole("link", {
      name: /abrir caderno de questões: atos administrativos/i,
    });
    expect(externalLink).toHaveAttribute("href", "https://www.tecconcursos.com.br/s/Q12345");
    expect(externalLink).toHaveAttribute("rel", "noopener noreferrer");

    // 2. Cadastro em lote colando múltiplas linhas
    fireEvent.click(screen.getByRole("button", { name: /adicionar em lote/i }));
    fireEvent.change(screen.getByLabelText(/lista de tópicos \(um por linha\)/i), {
      target: {
        value: "Poderes Administrativos\n\nLicitações (Lei 14.133/2021)\n",
      },
    });
    fireEvent.click(screen.getByRole("button", { name: /importar tópicos/i }));

    expect(await screen.findByText("Poderes Administrativos")).toBeInTheDocument();
    expect(screen.getByText("Licitações (Lei 14.133/2021)")).toBeInTheDocument();
    expect(
      backend.requests.some(
        (r) => r.method === "POST" && r.url === "/api/v1/subjects/sub-1/topics/bulk",
      ),
    ).toBe(true);

    // 3. Edita tópico importado adicionando link externo do Qconcursos
    fireEvent.click(screen.getByRole("button", { name: /editar poderes administrativos/i }));
    fireEvent.change(screen.getByLabelText(/nome do tópico/i), {
      target: { value: "Poderes e Deveres Administrativos" },
    });
    fireEvent.change(screen.getByLabelText(/link do caderno de questões/i), {
      target: { value: "https://www.qconcursos.com/questoes/999" },
    });
    fireEvent.click(screen.getByRole("button", { name: /salvar tópico/i }));

    expect(await screen.findByText("Poderes e Deveres Administrativos")).toBeInTheDocument();
    expect(
      screen.getByRole("link", {
        name: /abrir caderno de questões: poderes e deveres administrativos/i,
      }),
    ).toHaveAttribute("href", "https://www.qconcursos.com/questoes/999");

    // 4. Alterna conclusão do tópico via checkbox acessível
    const checkbox = screen.getByRole("checkbox", {
      name: /marcar atos administrativos como concluído/i,
    });
    expect(checkbox).not.toBeChecked();
    fireEvent.click(checkbox);
    await waitFor(() => {
      expect(checkbox).toBeChecked();
    });

    // 5. Exclui tópico com confirmação inline
    fireEvent.click(
      screen.getByRole("button", { name: /excluir poderes e deveres administrativos/i }),
    );
    const confirmTopicZone = await screen.findByRole("group", {
      name: /confirmar exclusão do tópico/i,
    });
    fireEvent.click(
      within(confirmTopicZone).getByRole("button", { name: /confirmar exclusão/i }),
    );

    await waitFor(() => {
      expect(screen.queryByText("Poderes e Deveres Administrativos")).not.toBeInTheDocument();
    });
    expect(screen.getByText("Atos Administrativos")).toBeInTheDocument();
    expect(screen.getByText("Licitações (Lei 14.133/2021)")).toBeInTheDocument();
  }, 15000);

  it("mescla dois ou mais editais e exibe o resumo de deduplicação na tela /editais", async () => {
    const backend = createMockPlansBackend({
      plans: [
        {
          id: "plan-pf",
          name: "PF Agente",
          description: "Polícia Federal",
          examDate: null,
          active: true,
          createdAt: "2026-12-28T16:00:00Z",
          updatedAt: "2026-12-28T16:00:00Z",
        },
        {
          id: "plan-prf",
          name: "PRF Policial",
          description: "Polícia Rodoviária",
          examDate: null,
          active: false,
          createdAt: "2026-12-28T16:01:00Z",
          updatedAt: "2026-12-28T16:01:00Z",
        },
      ],
    });

    renderEditaisPage();

    expect(await screen.findByRole("heading", { name: "PF Agente" })).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /mesclar editais/i }));

    const mergeForm = await screen.findByRole("form", { name: /mesclar editais/i });
    fireEvent.click(within(mergeForm).getByRole("checkbox", { name: /pf agente/i }));
    fireEvent.click(within(mergeForm).getByRole("checkbox", { name: /prf policial/i }));
    fireEvent.change(within(mergeForm).getByLabelText(/nome do edital mesclado/i), {
      target: { value: "PF + PRF Unificado" },
    });
    fireEvent.click(
      within(mergeForm).getByRole("checkbox", { name: /ativar novo edital/i }),
    );
    fireEvent.click(within(mergeForm).getByRole("button", { name: /confirmar mesclagem/i }));

    expect(
      await screen.findByRole("status"),
    ).toHaveTextContent(/pf \+ prf unificado.*3 matérias \(1 unificadas\).*5 tópicos \(1 unificados\)/i);

    const mergeRequest = backend.requests.find(
      (r) => r.method === "POST" && r.url === "/api/v1/plans/merge",
    );
    expect(mergeRequest).toBeDefined();
    expect(mergeRequest?.body).toMatchObject({
      sourcePlanIds: ["plan-pf", "plan-prf"],
      name: "PF + PRF Unificado",
      activate: true,
    });
  }, 15000);

  it("trava criação de 2º edital e templates para estudante no plano FREE após atingir 1 edital e inicia checkout Pro", async () => {
    const backend = createMockPlansBackend({
      planType: "FREE",
      plans: [
        {
          id: "plan-free-1",
          name: "Edital Único Free",
          description: null,
          examDate: null,
          active: true,
          createdAt: "2026-12-28T16:00:00Z",
          updatedAt: "2026-12-28T16:00:00Z",
        },
      ],
    });

    const redirectSpy = vi
      .spyOn(billingApi, "redirectToCheckoutUrl")
      .mockImplementation(() => {});

    renderEditaisPage();

    expect(await screen.findByRole("heading", { name: "Edital Único Free" })).toBeInTheDocument();
    expect(
      await screen.findByText(/plano free: limite de 1 edital atingido/i),
    ).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /novo edital/i })).toBeDisabled();
    expect(screen.getByRole("button", { name: /template policial/i })).toBeDisabled();

    fireEvent.click(screen.getByRole("button", { name: /assinar pro/i }));

    await waitFor(() => {
      expect(redirectSpy).toHaveBeenCalledWith(
        "https://checkout.stripe.com/c/pay/cs_test_editais",
      );
    });
    expect(
      backend.requests.some(
        (r) => r.method === "POST" && r.url === "/api/v1/billing/checkout",
      ),
    ).toBe(true);
  }, 15000);

  it("extrai rascunho de texto ou PDF por IA, permite revisar matérias/pesos/tópicos e importa em /editais", async () => {
    const backend = createMockPlansBackend({
      planType: "FREE",
      emailVerified: true,
      extractionRemaining: 1,
    });

    renderEditaisPage();

    expect(
      await screen.findByText(
        /você ainda não possui editais cadastrados/i,
        {},
        { timeout: 4000 },
      ),
    ).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /extrair edital com ia/i }));

    const extractorPanel = await screen.findByRole("region", {
      name: /extrator de edital por ia/i,
    });
    expect(within(extractorPanel).getByText(/1 restante este mês/i)).toBeInTheDocument();

    // Extrai a partir do texto colado
    fireEvent.click(within(extractorPanel).getByRole("button", { name: /colar texto/i }));
    fireEvent.change(within(extractorPanel).getByLabelText(/conteúdo do edital/i), {
      target: {
        value:
          "CONTEUDO PROGRAMATICO DO EDITAL: LINGUA PORTUGUESA: Interpretacao de textos, morfologia, sintaxe e crase. DIREITO ADMINISTRATIVO: Atos administrativos e licitacoes.",
      },
    });
    fireEvent.click(
      within(extractorPanel).getByRole("button", { name: /gerar rascunho com ia/i }),
    );

    const reviewForm = await screen.findByRole("form", {
      name: /revisar rascunho extraído por ia/i,
    });
    expect(
      within(reviewForm).getByLabelText(/nome do edital extraído/i),
    ).toHaveValue("TRF — Analista extraído");

    // Revisa nome, peso e tópico antes de confirmar
    fireEvent.change(within(reviewForm).getByLabelText(/nome do edital extraído/i), {
      target: { value: "TRF 1ª Região — Revisado" },
    });
    fireEvent.change(within(reviewForm).getByLabelText(/peso da matéria 2/i), {
      target: { value: "3" },
    });
    const newTopicInput = within(reviewForm).getByLabelText(/novo tópico para matéria 2/i);
    fireEvent.change(newTopicInput, {
      target: { value: "Lei 14.133/2021" },
    });
    fireEvent.keyDown(newTopicInput, { key: "Enter", code: "Enter" });

    fireEvent.click(
      within(reviewForm).getByRole("button", { name: /confirmar e salvar edital/i }),
    );

    expect(await screen.findByRole("status")).toHaveTextContent(
      /trf 1ª região — revisado.*2 matérias.*4 tópicos/i,
    );
    expect(
      await screen.findByRole("heading", { name: "TRF 1ª Região — Revisado" }),
    ).toBeInTheDocument();

    const importReq = backend.requests.find(
      (r) => r.method === "POST" && r.url === "/api/v1/plans/import",
    );
    expect(importReq?.body).toMatchObject({
      name: "TRF 1ª Região — Revisado",
      examDate: "2027-07-18",
      subjects: [
        expect.objectContaining({ name: "Língua Portuguesa", weight: 3 }),
        expect.objectContaining({
          name: "Direito Administrativo",
          weight: 3,
          topics: [
            { name: "Atos Administrativos", externalQuestionsUrl: null },
            { name: "Lei 14.133/2021", externalQuestionsUrl: null },
          ],
        }),
      ],
    });
  }, 15000);

  it("envia PDF via FormData no extrator Pro e bloqueia Free sem e-mail verificado ou no limite 1/1", async () => {
    const unverifiedBackend = createMockPlansBackend({
      planType: "FREE",
      emailVerified: false,
    });
    const firstRender = renderEditaisPage();

    expect(
      await screen.findByText(/confirme seu e-mail para liberar a extração por ia/i),
    ).toBeInTheDocument();
    expect(
      screen.getByRole("button", { name: /extrair edital com ia/i }),
    ).toBeDisabled();
    expect(unverifiedBackend.requests.some((r) => r.url === "/api/v1/plans/ai-extract")).toBe(
      false,
    );

    firstRender.unmount();

    const proBackend = createMockPlansBackend({
      planType: "PRO",
      emailVerified: true,
    });
    renderEditaisPage();

    fireEvent.click(await screen.findByRole("button", { name: /extrair edital com ia/i }));
    const extractorPanel = await screen.findByRole("region", {
      name: /extrator de edital por ia/i,
    });

    const pdfInput = within(extractorPanel).getByLabelText(/arquivo pdf do edital/i);
    const pdfFile = new File(["%PDF-1.4 conteudo"], "edital-pc.pdf", {
      type: "application/pdf",
    });
    fireEvent.change(pdfInput, { target: { files: [pdfFile] } });
    fireEvent.click(
      within(extractorPanel).getByRole("button", { name: /gerar rascunho com ia/i }),
    );

    const reviewForm = await screen.findByRole("form", {
      name: /revisar rascunho extraído por ia/i,
    });
    expect(
      within(reviewForm).getByLabelText(/nome do edital extraído/i),
    ).toHaveValue("Edital PDF Polícia Civil");
    const extractReq = proBackend.requests.find(
      (r) => r.method === "POST" && r.url === "/api/v1/plans/ai-extract",
    );
    expect(extractReq?.body).toBeInstanceOf(FormData);

    // Acordeão recolhível por matéria + "Recolher todas" / "Expandir todas"
    fireEvent.click(within(reviewForm).getByRole("button", { name: /recolher todas/i }));
    expect(
      within(reviewForm).queryByLabelText(/novo tópico para matéria 1/i),
    ).not.toBeInTheDocument();

    fireEvent.click(within(reviewForm).getByRole("button", { name: /expandir todas/i }));
    expect(
      within(reviewForm).getByLabelText(/novo tópico para matéria 1/i),
    ).toBeInTheDocument();

    // Importa e valida barra de conclusão + link direto "Estudar" nos tópicos salvos
    fireEvent.click(
      within(reviewForm).getByRole("button", { name: /confirmar e salvar edital/i }),
    );
    expect(await screen.findByText(/0 de \d+ concluídos \(0%\)/i)).toBeInTheDocument();
    const studyLinks = screen.getAllByRole("link", { name: /^estudar$/i });
    expect(studyLinks.length).toBeGreaterThanOrEqual(1);
    expect(studyLinks[0]).toHaveAttribute("href", expect.stringMatching(/^\/foco\?topicId=/));
  }, 15000);

  it("exibe os 8 templates prontos (incluindo INSS, Bancos, Fiscal, OAB e ENEM) e provisiona com 1 clique", async () => {
    const backend = createMockPlansBackend({ planType: "PRO" });
    renderEditaisPage();

    const templatesRegion = await screen.findByRole("region", {
      name: /templates de editais prontos/i,
    });
    for (const label of [
      /template policial/i,
      /template tribunais/i,
      /template administrativo/i,
      /template inss/i,
      /template bancos/i,
      /template fiscal/i,
      /template oab/i,
      /template enem/i,
    ]) {
      expect(within(templatesRegion).getByRole("button", { name: label })).toBeInTheDocument();
    }

    fireEvent.click(within(templatesRegion).getByRole("button", { name: /template inss/i }));

    expect(
      await screen.findByRole("heading", { name: /INSS — Técnico do Seguro Social/i }),
    ).toBeInTheDocument();
    expect(
      backend.requests.some(
        (r) => r.method === "POST" && r.url === "/api/v1/plans/templates/INSS",
      ),
    ).toBe(true);
  }, 15000);

  it("gerencia anotações do Caderno de Erros dentro de um tópico em /editais", async () => {
    createMockPlansBackend({
      planType: "PRO",
      plans: [
        {
          id: "plan-adm",
          name: "TRF Técnico",
          description: null,
          examDate: null,
          active: true,
          createdAt: "2026-12-26T12:00:00Z",
          updatedAt: "2026-12-26T12:00:00Z",
        },
      ],
      subjects: [
        {
          id: "sub-adm",
          planId: "plan-adm",
          name: "Direito Administrativo",
          colorHex: "#0EA5E9",
          weight: 3,
          cycleOrder: 0,
          createdAt: "2026-12-26T12:00:00Z",
          updatedAt: "2026-12-26T12:00:00Z",
        },
      ],
      topics: [
        {
          id: "top-atos",
          subjectId: "sub-adm",
          name: "Atos Administrativos",
          externalQuestionsUrl: null,
          completed: false,
          sortOrder: 0,
          createdAt: "2026-12-26T12:00:00Z",
          updatedAt: "2026-12-26T12:00:00Z",
        },
      ],
    });

    renderEditaisPage();

    expect(
      await screen.findByText("Direito Administrativo", {}, { timeout: 4000 }),
    ).toBeInTheDocument();
    expect(await screen.findByText("Atos Administrativos")).toBeInTheDocument();

    fireEvent.click(
      screen.getByRole("button", { name: /caderno de erros: atos administrativos/i }),
    );

    const errorPanel = await screen.findByRole("region", {
      name: /caderno de erros de atos administrativos/i,
    });
    fireEvent.change(within(errorPanel).getByLabelText(/resumo do erro/i), {
      target: { value: "Presunção de legitimidade admite prova em contrário" },
    });
    fireEvent.click(within(errorPanel).getByRole("button", { name: /adicionar anotação/i }));

    expect(
      await within(errorPanel).findByText(/presunção de legitimidade admite prova em contrário/i),
    ).toBeInTheDocument();

    fireEvent.click(within(errorPanel).getByRole("button", { name: /excluir anotação/i }));

    await waitFor(() => {
      expect(
        within(errorPanel).queryByText(/presunção de legitimidade admite prova em contrário/i),
      ).not.toBeInTheDocument();
    });
  }, 15000);
});
