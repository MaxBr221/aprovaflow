import type { AxiosAdapter, InternalAxiosRequestConfig } from "axios";
import { AxiosError, AxiosHeaders } from "axios";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it } from "vitest";
import App from "@/App";
import { AuthProvider } from "@/auth/AuthContext";
import { apiClient, setStoredAccessToken } from "@/lib/api";

const UNVERIFIED_USER = {
  id: "11111111-1111-1111-1111-111111111111",
  name: "Maria Concurseira",
  email: "maria@example.com",
  authProvider: "LOCAL" as const,
  emailVerified: false,
  planType: "FREE" as const,
  weeklyGoalMinutes: 600,
  currentStreakDays: 3,
  lastStudyDate: "2026-12-29",
  createdAt: "2026-12-29T12:00:00Z",
};

function installMockBackend(
  handler: (req: {
    method: string;
    url: string;
    body: unknown;
    authorization?: string;
  }) => { status: number; data: unknown },
) {
  const adapter: AxiosAdapter = async (config: InternalAxiosRequestConfig) => {
    const method = (config.method ?? "get").toUpperCase();
    const url = config.url ?? "";
    const body = typeof config.data === "string" ? JSON.parse(config.data) : config.data;
    const authorization = AxiosHeaders.from(config.headers).get("Authorization")?.toString();

    const result = handler({ method, url, body, authorization });
    if (result.status >= 400) {
      throw new AxiosError("HTTP error", "ERR_BAD_REQUEST", config, null, {
        data: result.data,
        status: result.status,
        statusText: "Error",
        headers: {},
        config,
      });
    }
    return {
      data: result.data,
      status: result.status,
      statusText: "OK",
      headers: {},
      config,
    };
  };
  apiClient.defaults.adapter = adapter;
}

function renderApp(initialRoute: string) {
  return render(
    <MemoryRouter initialEntries={[initialRoute]}>
      <AuthProvider googleClientId={null}>
        <App />
      </AuthProvider>
    </MemoryRouter>,
  );
}

describe("Verificação de e-mail e recuperação de senha (EVL-01)", () => {
  beforeEach(() => {
    localStorage.clear();
  });

  it("exibe link Esqueci minha senha em /login e envia solicitação em /forgot-password", async () => {
    let capturedEmail: unknown = null;
    setStoredAccessToken("stale-expired-token");

    installMockBackend(({ method, url, body, authorization }) => {
      if (method === "GET" && url === "/api/v1/auth/me") {
        return { status: 401, data: { detail: "Token expirado." } };
      }
      if (method === "POST" && url === "/api/v1/auth/forgot-password") {
        expect(authorization).toBeUndefined();
        capturedEmail = (body as { email?: string })?.email;
        return {
          status: 200,
          data: {
            message:
              "Se este e-mail estiver cadastrado com login local, enviaremos as instruções para redefinir sua senha.",
          },
        };
      }
      return { status: 404, data: {} };
    });

    renderApp("/login");

    const forgotLink = await screen.findByRole("link", { name: /esqueci minha senha/i });
    expect(forgotLink).toHaveAttribute("href", "/forgot-password");
    fireEvent.click(forgotLink);

    expect(
      await screen.findByRole("heading", { name: /recuperar senha/i }),
    ).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText(/e-mail/i), {
      target: { value: "maria@example.com" },
    });
    fireEvent.click(screen.getByRole("button", { name: /enviar instruções/i }));

    expect(
      await screen.findByText(/enviaremos as instruções para redefinir sua senha/i),
    ).toBeInTheDocument();
    expect(capturedEmail).toBe("maria@example.com");
  });

  it("valida senhas em /reset-password?token=... e conclui redefinição", async () => {
    let capturedResetBody: unknown = null;

    installMockBackend(({ method, url, body }) => {
      if (method === "POST" && url === "/api/v1/auth/reset-password") {
        capturedResetBody = body;
        return {
          status: 200,
          data: {
            message: "Senha redefinida com sucesso. Já é possível entrar com a nova senha.",
          },
        };
      }
      return { status: 404, data: {} };
    });

    renderApp("/reset-password?token=token-reset-123");

    expect(
      await screen.findByRole("heading", { name: /redefinir senha/i }),
    ).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText(/^nova senha$/i), {
      target: { value: "SenhaNova!2026" },
    });
    fireEvent.change(screen.getByLabelText(/confirmar nova senha/i), {
      target: { value: "Diferente!2026" },
    });
    fireEvent.click(screen.getByRole("button", { name: /salvar nova senha/i }));

    expect(await screen.findByRole("alert")).toHaveTextContent(/não conferem/i);
    expect(capturedResetBody).toBeNull();

    fireEvent.change(screen.getByLabelText(/confirmar nova senha/i), {
      target: { value: "SenhaNova!2026" },
    });
    fireEvent.click(screen.getByRole("button", { name: /salvar nova senha/i }));

    expect(
      await screen.findByText(/senha redefinida com sucesso/i),
    ).toBeInTheDocument();
    expect(capturedResetBody).toEqual({
      token: "token-reset-123",
      newPassword: "SenhaNova!2026",
    });
    expect(screen.getByRole("link", { name: /entrar com nova senha/i })).toHaveAttribute(
      "href",
      "/login",
    );
  });

  it("mostra banner de verificação no AppShell, permite reenvio autenticado e verifica em /verify-email", async () => {
    setStoredAccessToken("jwt-valido");
    let verified = false;
    let resendAuthHeader: string | undefined;

    installMockBackend(({ method, url, body, authorization }) => {
      if (method === "GET" && url === "/api/v1/auth/me") {
        return {
          status: 200,
          data: { ...UNVERIFIED_USER, emailVerified: verified },
        };
      }
      if (method === "GET" && url === "/api/v1/dashboard/today") {
        return {
          status: 200,
          data: {
            activePlanId: null,
            activePlanName: null,
            nextTopic: null,
            dueReviewsCount: 0,
            studiedMinutesThisWeek: 0,
            weeklyGoalMinutes: 600,
            currentStreakDays: 3,
          },
        };
      }
      if (method === "POST" && url === "/api/v1/auth/resend-verification") {
        resendAuthHeader = authorization;
        return {
          status: 200,
          data: {
            message: "Se a conta estiver pendente de confirmação, você receberá um novo link por e-mail.",
          },
        };
      }
      if (method === "POST" && url === "/api/v1/auth/verify-email") {
        const payload = body as { token?: string };
        if (payload.token === "token-verificacao-ok") {
          verified = true;
          return {
            status: 200,
            data: { message: "E-mail verificado com sucesso.", emailVerified: true },
          };
        }
        return {
          status: 422,
          data: { detail: "Link de verificação inválido ou expirado." },
        };
      }
      return { status: 404, data: {} };
    });

    const firstRender = renderApp("/");

    expect(
      await screen.findByText(/confirme seu e-mail/i),
    ).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /reenviar verificação/i }));
    expect(
      await screen.findByText(/você receberá um novo link por e-mail/i),
    ).toBeInTheDocument();
    expect(resendAuthHeader).toBe("Bearer jwt-valido");

    firstRender.unmount();

    // Visitando /verify-email já autenticado confirma o e-mail e remove o banner ao voltar
    renderApp("/verify-email?token=token-verificacao-ok");

    expect(
      await screen.findByText(/e-mail verificado com sucesso/i),
    ).toBeInTheDocument();

    const goTodayLink = screen.getByRole("link", { name: /ir para hoje/i });
    fireEvent.click(goTodayLink);

    await waitFor(() => {
      expect(screen.queryByText(/confirme seu e-mail/i)).not.toBeInTheDocument();
    });
  });

  it("permite verificar e reenviar e-mail em /verify-email mesmo sem estar logado", async () => {
    let resentEmail: unknown = null;

    installMockBackend(({ method, url, body }) => {
      if (method === "POST" && url === "/api/v1/auth/verify-email") {
        return {
          status: 422,
          data: { detail: "Link de verificação inválido ou expirado." },
        };
      }
      if (method === "POST" && url === "/api/v1/auth/resend-verification") {
        resentEmail = (body as { email?: string })?.email;
        return {
          status: 200,
          data: {
            message: "Se a conta estiver pendente de confirmação, você receberá um novo link por e-mail.",
          },
        };
      }
      return { status: 404, data: {} };
    });

    renderApp("/verify-email?token=expirado");

    expect(
      await screen.findByText(/link de verificação inválido ou expirado/i),
    ).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText(/e-mail/i), {
      target: { value: "maria@example.com" },
    });
    fireEvent.click(screen.getByRole("button", { name: /reenviar verificação/i }));

    expect(
      await screen.findByText(/você receberá um novo link por e-mail/i),
    ).toBeInTheDocument();
    expect(resentEmail).toBe("maria@example.com");
  });

  it("preserva verificação de e-mail em /verify-email mesmo quando /me atrasado responde emailVerified=false depois", async () => {
    setStoredAccessToken("jwt-valido");

    let resolveMe!: (value: { status: number; data: unknown }) => void;
    const delayedMe = new Promise<{ status: number; data: unknown }>((resolve) => {
      resolveMe = resolve;
    });

    const adapter: AxiosAdapter = async (config: InternalAxiosRequestConfig) => {
      const method = (config.method ?? "get").toUpperCase();
      const url = config.url ?? "";

      if (method === "GET" && url === "/api/v1/auth/me") {
        const result = await delayedMe;
        return { data: result.data, status: result.status, statusText: "OK", headers: {}, config };
      }
      if (method === "POST" && url === "/api/v1/auth/verify-email") {
        return {
          data: { message: "E-mail verificado com sucesso.", emailVerified: true },
          status: 200,
          statusText: "OK",
          headers: {},
          config,
        };
      }
      if (method === "GET" && url === "/api/v1/dashboard/today") {
        return {
          data: {
            activePlanId: null,
            activePlanName: null,
            nextTopic: null,
            dueReviewsCount: 0,
            studiedMinutesThisWeek: 0,
            weeklyGoalMinutes: 600,
            currentStreakDays: 3,
          },
          status: 200,
          statusText: "OK",
          headers: {},
          config,
        };
      }
      throw new AxiosError("Not found", "ERR_BAD_REQUEST", config, null, {
        data: {},
        status: 404,
        statusText: "Not Found",
        headers: {},
        config,
      });
    };
    apiClient.defaults.adapter = adapter;

    renderApp("/verify-email?token=token-racy");

    // /verify-email termina ANTES de /auth/me resolver
    expect(await screen.findByText(/e-mail verificado com sucesso/i)).toBeInTheDocument();

    // /auth/me atrasado entrega snapshot antigo (emailVerified: false)
    resolveMe({ status: 200, data: { ...UNVERIFIED_USER, emailVerified: false } });

    const goTodayLink = await screen.findByRole("link", { name: /ir para hoje/i });
    fireEvent.click(goTodayLink);

    expect(await screen.findByRole("heading", { name: /^hoje$/i })).toBeInTheDocument();
    expect(screen.queryByText(/confirme seu e-mail/i)).not.toBeInTheDocument();
  });
});
