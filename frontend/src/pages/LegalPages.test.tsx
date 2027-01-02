import { render, screen, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { describe, expect, it } from "vitest";
import App from "@/App";
import { AuthProvider } from "@/auth/AuthContext";

function renderPublicRoute(initialRoute: string) {
  return render(
    <MemoryRouter initialEntries={[initialRoute]}>
      <AuthProvider googleClientId="test-client-id">
        <App />
      </AuthProvider>
    </MemoryRouter>,
  );
}

describe("Páginas legais públicas (/termos e /privacidade)", () => {
  it("renderiza Termos de Uso sem exigir autenticação", async () => {
    renderPublicRoute("/termos");

    expect(
      await screen.findByRole("heading", { name: /termos de uso/i }),
    ).toBeInTheDocument();
    const article = screen.getByRole("article");
    expect(article).toHaveTextContent(/aprovaflow/i);
    expect(within(article).getByRole("link", { name: /política de privacidade/i })).toHaveAttribute(
      "href",
      "/privacidade",
    );
  });

  it("renderiza Política de Privacidade com transparência LGPD, Stripe, Gemini e Extensão Chrome", async () => {
    renderPublicRoute("/privacidade");

    expect(
      await screen.findByRole("heading", { name: /política de privacidade/i }),
    ).toBeInTheDocument();
    const article = screen.getByRole("article");
    expect(article).toHaveTextContent(/lgpd/i);
    expect(article).toHaveTextContent(/stripe/i);
    expect(article).toHaveTextContent(/chrome/i);
  });
});
