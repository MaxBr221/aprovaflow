import { screen } from "@testing-library/react";
import App from "./App";
import { AuthProvider } from "@/auth/AuthContext";
import { renderWithRouter } from "@/test/render";

describe("App", () => {
  beforeEach(() => {
    localStorage.clear();
  });

  it("redireciona visitante não autenticado em / para a tela de login com opção Google", async () => {
    renderWithRouter(
      <AuthProvider>
        <App />
      </AuthProvider>,
    );

    expect(
      await screen.findByRole("heading", { name: /entrar no aprovaflow/i }),
    ).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /entrar com google/i })).toBeInTheDocument();
  });
});
