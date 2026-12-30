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

function createReviewsBackendMock(items: MockReviewItem[]) {
  const reviewRequests: Array<{ url: string; params: unknown }> = [];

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

    if (method === "GET" && url.startsWith("/api/v1/reviews")) {
      reviewRequests.push({ url, params: config.params });
      const dueTodayParam =
        config.params && typeof config.params === "object"
          ? Boolean((config.params as { dueToday?: unknown }).dueToday)
          : url.includes("dueToday=true");

      const scoped = dueTodayParam ? items.filter((item) => item.dueToday) : items;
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
      ]);
    }

    return reply(404, { detail: `Rota não mapeada: ${method} ${url}` });
  };

  apiClient.defaults.adapter = adapter;
  return { reviewRequests };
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
});
