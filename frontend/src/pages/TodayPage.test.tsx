import type { AxiosAdapter, InternalAxiosRequestConfig } from "axios";
import { AxiosError } from "axios";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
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
  currentStreakDays: 6,
  lastStudyDate: "2026-12-28",
  createdAt: "2026-12-26T12:00:00Z",
};

interface MockTodayPayload {
  hasActivePlan: boolean;
  activePlanId: string | null;
  activePlanName: string | null;
  nextTopic: {
    topicId: string;
    topicName: string;
    subjectId: string;
    subjectName: string;
    subjectColorHex: string;
    externalQuestionsUrl: string | null;
  } | null;
  dueReviewsCount: number;
  weeklyStudiedMinutes: number;
  weeklyGoalMinutes: number;
  currentStreakDays: number;
}

function createTodayBackendMock(payload: MockTodayPayload) {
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
      return reply(200, SAMPLE_USER);
    }
    if (method === "GET" && url === "/api/v1/dashboard/today") {
      return reply(200, payload);
    }

    // Rotas usadas após clicar "Iniciar Estudo" -> /foco?topicId=top-next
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
          id: "sub-const",
          planId: "plan-pf",
          name: "Direito Constitucional",
          colorHex: "#7C3AED",
          weight: 3,
          cycleOrder: 0,
          createdAt: "2026-12-26T12:00:00Z",
          updatedAt: "2026-12-26T12:00:00Z",
        },
      ]);
    }
    if (method === "GET" && url === "/api/v1/subjects/sub-const/topics") {
      return reply(200, [
        {
          id: "top-next",
          subjectId: "sub-const",
          name: "Direitos Fundamentais",
          externalQuestionsUrl: "https://www.tecconcursos.com.br/s/Q555",
          completed: false,
          sortOrder: 0,
          createdAt: "2026-12-26T12:00:00Z",
          updatedAt: "2026-12-26T12:00:00Z",
        },
      ]);
    }

    return reply(404, { detail: `Rota não mapeada: ${method} ${url}` });
  };

  apiClient.defaults.adapter = adapter;
}

function renderTodayRoute() {
  setStoredAccessToken("valid-jwt");
  return render(
    <MemoryRouter initialEntries={["/"]}>
      <AuthProvider googleClientId="test-client-id">
        <App />
      </AuthProvider>
    </MemoryRouter>,
  );
}

describe("Tela Hoje (DAS-02)", () => {
  beforeEach(() => {
    localStorage.clear();
  });

  it("exibe Próximo da Fila, alerta de revisões, barra da meta semanal, ofensiva e navega para /foco?topicId=", async () => {
    createTodayBackendMock({
      hasActivePlan: true,
      activePlanId: "plan-pf",
      activePlanName: "Polícia Federal",
      nextTopic: {
        topicId: "top-next",
        topicName: "Direitos Fundamentais",
        subjectId: "sub-const",
        subjectName: "Direito Constitucional",
        subjectColorHex: "#7C3AED",
        externalQuestionsUrl: "https://www.tecconcursos.com.br/s/Q555",
      },
      dueReviewsCount: 4,
      weeklyStudiedMinutes: 300,
      weeklyGoalMinutes: 600,
      currentStreakDays: 6,
    });

    renderTodayRoute();

    expect(await screen.findByRole("heading", { name: /^hoje$/i })).toBeInTheDocument();

    // 1. Faixa de alerta de revisões para hoje
    expect(await screen.findByText(/4 revisões para hoje/i)).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /ir para revisões/i })).toHaveAttribute(
      "href",
      "/revisoes",
    );

    // 2. Barra de progresso da meta semanal e ofensiva
    const progressBar = screen.getByRole("progressbar", { name: /meta semanal/i });
    expect(progressBar).toHaveAttribute("aria-valuenow", "300");
    expect(progressBar).toHaveAttribute("aria-valuemax", "600");
    expect(screen.getByText(/300 de 600 min/i)).toBeInTheDocument();
    expect(screen.getByText(/50%/)).toBeInTheDocument();
    expect(screen.getByText(/6 dias seguidos/i)).toBeInTheDocument();

    // 3. Card principal "Próximo da Fila" com botão "Iniciar Estudo" e caderno externo seguro
    expect(screen.getByRole("heading", { name: /próximo da fila/i })).toBeInTheDocument();
    expect(screen.getByText("Direito Constitucional")).toBeInTheDocument();
    expect(screen.getByText("Direitos Fundamentais")).toBeInTheDocument();

    const externalLink = screen.getByRole("link", { name: /abrir caderno/i });
    expect(externalLink).toHaveAttribute("href", "https://www.tecconcursos.com.br/s/Q555");
    expect(externalLink).toHaveAttribute("rel", "noopener noreferrer");

    const startStudyLink = screen.getByRole("link", { name: /iniciar estudo/i });
    expect(startStudyLink).toHaveAttribute("href", "/foco?topicId=top-next");

    fireEvent.click(startStudyLink);

    expect(
      await screen.findByRole("heading", { name: /foco \/ cronômetro/i }),
    ).toBeInTheDocument();
    const topicSelect = (await screen.findByLabelText(/tópico de estudo/i)) as HTMLSelectElement;
    await waitFor(() => {
      expect(topicSelect.value).toBe("top-next");
    });
  }, 15000);

  it("exibe estados orientativos quando não há edital ativo ou quando todos os tópicos foram concluídos", async () => {
    createTodayBackendMock({
      hasActivePlan: false,
      activePlanId: null,
      activePlanName: null,
      nextTopic: null,
      dueReviewsCount: 0,
      weeklyStudiedMinutes: 0,
      weeklyGoalMinutes: 600,
      currentStreakDays: 0,
    });

    const firstRender = renderTodayRoute();
    expect(
      await screen.findByText(/nenhum edital ativo configurado/i),
    ).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /configurar meu edital/i })).toHaveAttribute(
      "href",
      "/editais",
    );
    expect(screen.getByText(/nenhuma revisão pendente para hoje/i)).toBeInTheDocument();
    firstRender.unmount();

    createTodayBackendMock({
      hasActivePlan: true,
      activePlanId: "plan-pf",
      activePlanName: "Polícia Federal",
      nextTopic: null,
      dueReviewsCount: 1,
      weeklyStudiedMinutes: 720,
      weeklyGoalMinutes: 600,
      currentStreakDays: 1,
    });

    renderTodayRoute();
    expect(await screen.findByText(/1 revisão para hoje/i)).toBeInTheDocument();
    expect(
      screen.getByText(/todos os tópicos do edital ativo foram concluídos/i),
    ).toBeInTheDocument();
    expect(screen.getByText(/1 dia seguido/i)).toBeInTheDocument();
  });
});
