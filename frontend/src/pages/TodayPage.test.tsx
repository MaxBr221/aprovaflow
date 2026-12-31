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
  currentStreakDays: 6,
  lastStudyDate: "2026-12-28",
  restWeekdays: [] as string[],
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
  examProjection?: {
    examDate: string | null;
    daysUntilExam: number | null;
    totalTopicsCount: number;
    completedTopicsCount: number;
    pendingTopicsCount: number;
    completionPercentage: number;
    estimatedDaysToFinish: number | null;
    projectedCompletionDate: string | null;
    requiredMinutesPerWeek: number | null;
    paceStatus:
      | "ON_TRACK"
      | "BEHIND"
      | "COMPLETED"
      | "NO_EXAM_DATE"
      | "NO_TOPICS"
      | "EXAM_PASSED"
      | "EXAM_TODAY";
  } | null;
}

function createTodayBackendMock(payload: MockTodayPayload) {
  let currentUser = { ...SAMPLE_USER };
  const profilePatches: Array<Record<string, unknown>> = [];
  const adapter: AxiosAdapter = async (config: InternalAxiosRequestConfig) => {
    const method = (config.method ?? "get").toUpperCase();
    const url = config.url ?? "";
    const body =
      typeof config.data === "string"
        ? (JSON.parse(config.data) as Record<string, unknown>)
        : ((config.data ?? {}) as Record<string, unknown>);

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
      return reply(200, currentUser);
    }
    if (method === "PATCH" && url === "/api/v1/users/me") {
      profilePatches.push(body);
      currentUser = {
        ...currentUser,
        name: typeof body.name === "string" ? body.name : currentUser.name,
        weeklyGoalMinutes:
          typeof body.weeklyGoalMinutes === "number"
            ? body.weeklyGoalMinutes
            : currentUser.weeklyGoalMinutes,
        restWeekdays: Array.isArray(body.restWeekdays)
          ? (body.restWeekdays as string[])
          : currentUser.restWeekdays,
      };
      return reply(200, currentUser);
    }
    if (method === "GET" && url === "/api/v1/dashboard/today") {
      return reply(200, { ...payload, weeklyGoalMinutes: currentUser.weeklyGoalMinutes });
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
  return { profilePatches };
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

  it("permite editar meta semanal e nome pela tela Hoje e atualiza barra de progresso", async () => {
    const mock = createTodayBackendMock({
      hasActivePlan: true,
      activePlanId: "plan-pf",
      activePlanName: "Polícia Federal",
      nextTopic: null,
      dueReviewsCount: 0,
      weeklyStudiedMinutes: 300,
      weeklyGoalMinutes: 600,
      currentStreakDays: 2,
    });

    renderTodayRoute();

    const progressBar = await screen.findByRole("progressbar", { name: /meta semanal/i });
    expect(progressBar).toHaveAttribute("aria-valuemax", "600");

    fireEvent.click(screen.getByRole("button", { name: /editar meta/i }));

    const dialog = await screen.findByRole("dialog", { name: /minha conta e meta semanal/i });
    fireEvent.change(within(dialog).getByLabelText(/meta semanal \(minutos\)/i), {
      target: { value: "1200" },
    });
    fireEvent.click(within(dialog).getByRole("button", { name: /salvar configurações/i }));

    await waitFor(() => {
      expect(mock.profilePatches).toHaveLength(1);
    });
    expect(mock.profilePatches[0]).toMatchObject({ weeklyGoalMinutes: 1200 });
    expect(await screen.findByRole("progressbar", { name: /meta semanal/i })).toHaveAttribute(
      "aria-valuemax",
      "1200",
    );
    expect(screen.getByText(/300 de 1200 min/i)).toBeInTheDocument();
  }, 15000);

  it("exibe projeção de conclusão do edital até a prova no ritmo em dia e em atraso", async () => {
    createTodayBackendMock({
      hasActivePlan: true,
      activePlanId: "plan-pf",
      activePlanName: "Polícia Federal",
      nextTopic: null,
      dueReviewsCount: 0,
      weeklyStudiedMinutes: 120,
      weeklyGoalMinutes: 600,
      currentStreakDays: 2,
      examProjection: {
        examDate: "2027-01-12",
        daysUntilExam: 15,
        totalTopicsCount: 20,
        completedTopicsCount: 10,
        pendingTopicsCount: 10,
        completionPercentage: 50,
        estimatedDaysToFinish: 21,
        projectedCompletionDate: "2027-01-18",
        requiredMinutesPerWeek: 900,
        paceStatus: "BEHIND",
      },
    });

    const firstMount = renderTodayRoute();
    const projection = await screen.findByRole("region", {
      name: /projeção até a prova/i,
    });
    expect(projection).toHaveTextContent(/10 de 20 tópicos \(50%\)/i);
    expect(projection).toHaveTextContent(/faltam 15 dias/i);
    expect(projection).toHaveTextContent(/15,0 h\/sem/i);

    firstMount.unmount();

    createTodayBackendMock({
      hasActivePlan: true,
      activePlanId: "plan-pf",
      activePlanName: "Polícia Federal",
      nextTopic: null,
      dueReviewsCount: 0,
      weeklyStudiedMinutes: 300,
      weeklyGoalMinutes: 600,
      currentStreakDays: 4,
      examProjection: {
        examDate: "2027-02-20",
        daysUntilExam: 54,
        totalTopicsCount: 20,
        completedTopicsCount: 15,
        pendingTopicsCount: 5,
        completionPercentage: 75,
        estimatedDaysToFinish: 7,
        projectedCompletionDate: "2027-01-04",
        requiredMinutesPerWeek: 180,
        paceStatus: "ON_TRACK",
      },
    });

    renderTodayRoute();
    const onTrackProjection = await screen.findByRole("region", {
      name: /projeção até a prova/i,
    });
    expect(onTrackProjection).toHaveTextContent(/ritmo em dia até a prova/i);
    expect(onTrackProjection).toHaveTextContent(/15 de 20 tópicos \(75%\)/i);
  }, 15000);

  it("adapta sugestão do dia ao selecionar Tempo disponível e Energia em /hoje", async () => {
    createTodayBackendMock({
      hasActivePlan: true,
      activePlanId: "plan-pf",
      activePlanName: "Polícia Federal",
      nextTopic: {
        topicId: "top-atos",
        topicName: "Atos Administrativos",
        subjectId: "sub-adm",
        subjectName: "Direito Administrativo",
        subjectColorHex: "#0EA5E9",
        externalQuestionsUrl: null,
      },
      dueReviewsCount: 3,
      weeklyStudiedMinutes: 180,
      weeklyGoalMinutes: 600,
      currentStreakDays: 3,
      examProjection: null,
    });

    renderTodayRoute();

    const energySection = await screen.findByRole("region", {
      name: /tempo e energia/i,
    });
    fireEvent.click(within(energySection).getByRole("button", { name: /30 min/i }));
    fireEvent.click(within(energySection).getByRole("button", { name: /^leve$/i }));

    expect(energySection).toHaveTextContent(/sprint leve/i);
    expect(energySection).toHaveTextContent(/Atos Administrativos/i);

    fireEvent.click(within(energySection).getByRole("button", { name: /2h\+/i }));
    fireEvent.click(within(energySection).getByRole("button", { name: /^turbo$/i }));

    expect(energySection).toHaveTextContent(/bloco turbo/i);
    expect(energySection).toHaveTextContent(/3 revisões/i);
  }, 15000);

  it("permite configurar em 2 etapas até 2 dias de folga semanal e remover de volta para 0", async () => {
    const mock = createTodayBackendMock({
      hasActivePlan: true,
      activePlanId: "plan-pf",
      activePlanName: "Polícia Federal",
      nextTopic: null,
      dueReviewsCount: 0,
      weeklyStudiedMinutes: 120,
      weeklyGoalMinutes: 600,
      currentStreakDays: 6,
    });

    renderTodayRoute();
    await screen.findByRole("progressbar", { name: /meta semanal/i });

    fireEvent.click(screen.getByRole("button", { name: /editar meta/i }));
    const dialog = await screen.findByRole("dialog", { name: /minha conta e meta semanal/i });

    // Etapa 1: inicia em 0 dias; escolher 2 dias abre a Etapa 2 (chips da semana)
    expect(within(dialog).getByRole("button", { name: /^0 dias$/i })).toHaveAttribute(
      "aria-pressed",
      "true",
    );
    fireEvent.click(within(dialog).getByRole("button", { name: /^2 dias$/i }));

    // Selecionar apenas 1 e tentar salvar bloqueia com aviso claro
    fireEvent.click(within(dialog).getByRole("button", { name: /^domingo$/i }));
    fireEvent.click(within(dialog).getByRole("button", { name: /salvar configurações/i }));
    expect(await within(dialog).findByText(/escolha exatamente 2 dias de folga/i)).toBeInTheDocument();
    expect(mock.profilePatches).toHaveLength(0);

    // Completa o 2º dia (Sábado) — demais dias ficam travados ao atingir 2/2
    fireEvent.click(within(dialog).getByRole("button", { name: /^sábado$/i }));
    expect(within(dialog).getByRole("button", { name: /^segunda-feira$/i })).toBeDisabled();

    fireEvent.click(within(dialog).getByRole("button", { name: /salvar configurações/i }));

    await waitFor(() => {
      expect(mock.profilePatches).toHaveLength(1);
    });
    expect(mock.profilePatches[0]).toMatchObject({
      restWeekdays: ["SATURDAY", "SUNDAY"],
    });

    // Reabre e volta para 0 dias -> envia restWeekdays: []
    fireEvent.click(screen.getByRole("button", { name: /editar meta/i }));
    const reopened = await screen.findByRole("dialog", { name: /minha conta e meta semanal/i });
    expect(within(reopened).getByRole("button", { name: /^2 dias$/i })).toHaveAttribute(
      "aria-pressed",
      "true",
    );
    expect(within(reopened).getByRole("button", { name: /^domingo$/i })).toHaveAttribute(
      "aria-pressed",
      "true",
    );
    expect(within(reopened).getByRole("button", { name: /^sábado$/i })).toHaveAttribute(
      "aria-pressed",
      "true",
    );

    fireEvent.click(within(reopened).getByRole("button", { name: /^0 dias$/i }));
    fireEvent.click(within(reopened).getByRole("button", { name: /salvar configurações/i }));

    await waitFor(() => {
      expect(mock.profilePatches).toHaveLength(2);
    });
    expect(mock.profilePatches[1]).toMatchObject({ restWeekdays: [] });
  }, 15000);
});
