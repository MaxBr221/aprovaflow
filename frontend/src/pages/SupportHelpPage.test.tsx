import type { AxiosAdapter, InternalAxiosRequestConfig } from "axios";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, describe, expect, it } from "vitest";
import App from "@/App";
import { AuthProvider } from "@/auth/AuthContext";
import { apiClient, setStoredAccessToken } from "@/lib/api";

function renderRoute(initialRoute: string) {
  return render(
    <MemoryRouter initialEntries={[initialRoute]}>
      <AuthProvider googleClientId="test-client-id">
        <App />
      </AuthProvider>
    </MemoryRouter>,
  );
}

describe("Central de Ajuda e Suporte (/ajuda)", () => {
  afterEach(() => {
    localStorage.clear();
  });

  it("permite que visitante envie dúvida pré-cadastro em POST /api/v1/support/tickets", async () => {
    let submittedPayload: unknown = null;

    const adapter: AxiosAdapter = async (config: InternalAxiosRequestConfig) => {
      if ((config.method ?? "get").toUpperCase() === "POST" && config.url === "/api/v1/support/tickets") {
        submittedPayload = typeof config.data === "string" ? JSON.parse(config.data) : config.data;
        return {
          status: 201,
          statusText: "Created",
          headers: {},
          config,
          data: {
            id: "11111111-2222-3333-4444-555555555555",
            requesterName: "Carlos Visitante",
            requesterEmail: "carlos@example.com",
            category: "QUESTION",
            subject: "Dúvida sobre o plano Free",
            message: "Posso importar meu edital em PDF no Free?",
            pageUrl: "/ajuda",
            status: "OPEN",
            createdAt: "2027-01-01T21:20:00Z",
          },
        };
      }
      return { status: 200, statusText: "OK", headers: {}, config, data: {} };
    };
    apiClient.defaults.adapter = adapter;

    renderRoute("/ajuda");

    expect(
      await screen.findByRole("heading", { name: /ajuda e suporte/i }),
    ).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText(/seu nome/i), {
      target: { value: "Carlos Visitante" },
    });
    fireEvent.change(screen.getByLabelText(/seu e-mail/i), {
      target: { value: "carlos@example.com" },
    });
    fireEvent.change(screen.getByLabelText(/categoria/i), {
      target: { value: "QUESTION" },
    });
    fireEvent.change(screen.getByLabelText(/assunto/i), {
      target: { value: "Dúvida sobre o plano Free" },
    });
    fireEvent.change(screen.getByLabelText(/mensagem/i), {
      target: { value: "Posso importar meu edital em PDF no Free?" },
    });

    fireEvent.click(screen.getByRole("button", { name: /enviar mensagem/i }));

    expect(await screen.findByRole("status")).toHaveTextContent(/enviada com sucesso/i);
    expect(submittedPayload).toMatchObject({
      requesterName: "Carlos Visitante",
      requesterEmail: "carlos@example.com",
      category: "QUESTION",
      subject: "Dúvida sobre o plano Free",
      message: "Posso importar meu edital em PDF no Free?",
    });
  });

  it("carrega histórico de chamados quando autenticado e adiciona novo chamado enviado", async () => {
    setStoredAccessToken("valid-jwt");
    const adapter: AxiosAdapter = async (config: InternalAxiosRequestConfig) => {
      const method = (config.method ?? "get").toUpperCase();
      const url = config.url ?? "";
      const reply = (status: number, data: unknown) => ({
        status,
        statusText: String(status),
        headers: {},
        config,
        data,
      });

      if (method === "GET" && url === "/api/v1/auth/me") {
        return reply(200, {
          id: "11111111-1111-1111-1111-111111111111",
          name: "Ana Estudante",
          email: "ana@example.com",
          emailVerified: true,
          authProvider: "LOCAL",
          planType: "PRO",
          weeklyGoalMinutes: 1200,
          currentStreakDays: 4,
          lastStudyDate: "2027-01-01",
          createdAt: "2026-12-26T12:00:00Z",
        });
      }
      if (method === "GET" && url === "/api/v1/support/tickets/me") {
        return reply(200, [
          {
            id: "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
            requesterName: "Ana Estudante",
            requesterEmail: "ana@example.com",
            category: "FEEDBACK",
            subject: "Sugestão de atalho no Foco",
            message: "Seria ótimo ter atalho de teclado para Modo Zen.",
            pageUrl: "/foco",
            status: "RESOLVED",
            adminReply: "Já adicionamos o botão rápido de Modo Zen na tela de Foco!",
            repliedAt: "2027-01-01T19:30:00Z",
            createdAt: "2027-01-01T18:00:00Z",
          },
        ]);
      }
      if (method === "POST" && url === "/api/v1/support/tickets") {
        return reply(201, {
          id: "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb",
          requesterName: "Ana Estudante",
          requesterEmail: "ana@example.com",
          category: "BUG",
          subject: "Erro na captura da extensão",
          message: "Botão não apareceu em uma questão do QC.",
          pageUrl: "/ajuda",
          status: "OPEN",
          createdAt: "2027-01-01T21:25:00Z",
        });
      }
      return reply(200, {});
    };
    apiClient.defaults.adapter = adapter;

    renderRoute("/ajuda");

    expect(
      await screen.findByText(/sugestão de atalho no foco/i),
    ).toBeInTheDocument();
    expect(screen.getByText(/resposta da equipe aprovaflow/i)).toBeInTheDocument();
    expect(
      screen.getByText(/já adicionamos o botão rápido de modo zen/i),
    ).toBeInTheDocument();
    expect(screen.getByText(/ana@example.com/i)).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText(/categoria/i), {
      target: { value: "BUG" },
    });
    fireEvent.change(screen.getByLabelText(/assunto/i), {
      target: { value: "Erro na captura da extensão" },
    });
    fireEvent.change(screen.getByLabelText(/mensagem/i), {
      target: { value: "Botão não apareceu em uma questão do QC." },
    });
    fireEvent.click(screen.getByRole("button", { name: /enviar mensagem/i }));

    await waitFor(() => {
      expect(screen.getByText(/erro na captura da extensão/i)).toBeInTheDocument();
    });

    fireEvent.click(
      screen.getByText(/como usar a extensão do chrome no tec concursos/i),
    );
    expect(screen.getByText(/modo placar \(\/foco\)/i)).toBeInTheDocument();
    expect(screen.getByText(/modo capturar erro/i)).toBeInTheDocument();
  });
});
