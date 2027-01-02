import { screen } from "@testing-library/react";
import App from "./App";
import { AuthProvider } from "@/auth/AuthContext";
import { renderWithRouter } from "@/test/render";

describe("App", () => {
  beforeEach(() => {
    localStorage.clear();
  });

  it("exibe a landing page pública em / para visitantes não autenticados com links de cadastro, login e páginas legais", async () => {
    renderWithRouter(
      <AuthProvider>
        <App />
      </AuthProvider>,
    );

    expect(
      await screen.findByRole("heading", { name: /aprove sua vaga com ciclo inteligente/i }),
    ).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /^começar grátis agora$/i })).toHaveAttribute(
      "href",
      "/register",
    );
    expect(screen.getByRole("link", { name: /^entrar$/i })).toHaveAttribute("href", "/login");
    expect(screen.getByRole("link", { name: /termos de uso/i })).toHaveAttribute("href", "/termos");
    expect(screen.getByRole("link", { name: /política de privacidade/i })).toHaveAttribute(
      "href",
      "/privacidade",
    );
  });
});
