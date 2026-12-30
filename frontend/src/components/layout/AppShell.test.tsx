import { act, render, screen } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { afterEach, describe, expect, it, vi } from "vitest";
import { AppShell } from "./AppShell";

vi.mock("@/auth/AuthContext", () => ({
  useAuth: () => ({
    user: {
      id: "11111111-1111-1111-1111-111111111111",
      name: "Maria Concurseira",
      email: "maria@example.com",
      authProvider: "LOCAL",
      planType: "FREE",
      weeklyGoalMinutes: 600,
      currentStreakDays: 7,
      lastStudyDate: "2026-12-28",
      createdAt: "2026-12-26T12:00:00Z",
    },
    logout: vi.fn(),
  }),
}));

function mockDesktopMatchMedia(initialMatches: boolean) {
  let matches = initialMatches;
  const listeners = new Set<(event: MediaQueryListEvent) => void>();

  Object.defineProperty(window, "matchMedia", {
    writable: true,
    value: vi.fn((query: string) => ({
      get matches() {
        return query.includes("768px") ? matches : false;
      },
      media: query,
      onchange: null,
      addListener: (cb: (event: MediaQueryListEvent) => void) => listeners.add(cb),
      removeListener: (cb: (event: MediaQueryListEvent) => void) => listeners.delete(cb),
      addEventListener: (_type: string, cb: EventListenerOrEventListenerObject) => {
        if (typeof cb === "function") {
          listeners.add(cb as (event: MediaQueryListEvent) => void);
        }
      },
      removeEventListener: (_type: string, cb: EventListenerOrEventListenerObject) => {
        if (typeof cb === "function") {
          listeners.delete(cb as (event: MediaQueryListEvent) => void);
        }
      },
      dispatchEvent: () => false,
    })),
  });

  return (nextMatches: boolean) => {
    matches = nextMatches;
    for (const listener of listeners) {
      listener({ matches: nextMatches, media: "(min-width: 768px)" } as MediaQueryListEvent);
    }
  };
}

function renderShell(initialRoute = "/") {
  return render(
    <MemoryRouter initialEntries={[initialRoute]}>
      <Routes>
        <Route element={<AppShell />}>
          <Route path="/" element={<div>Conteúdo Hoje</div>} />
          <Route path="/editais" element={<div>Conteúdo Editais</div>} />
          <Route path="/foco" element={<div>Conteúdo Foco</div>} />
          <Route path="/revisoes" element={<div>Conteúdo Revisões</div>} />
          <Route path="/desempenho" element={<div>Conteúdo Desempenho</div>} />
        </Route>
      </Routes>
    </MemoryRouter>,
  );
}

describe("Layout responsivo AppShell (DAS-05)", () => {
  afterEach(() => {
    mockDesktopMatchMedia(false);
  });

  it("renderiza sidebar fixa no desktop (>= 768px) com as 5 rotas sem bottom-bar", () => {
    mockDesktopMatchMedia(true);

    renderShell("/desempenho");

    const sidebar = screen.getByRole("complementary", { name: /barra lateral/i });
    expect(sidebar).toBeInTheDocument();
    expect(screen.queryByRole("navigation", { name: /navegação mobile/i })).not.toBeInTheDocument();

    const navLinks = screen.getAllByRole("link");
    expect(navLinks).toHaveLength(5);
    expect(screen.getByRole("link", { name: /^desempenho$/i })).toHaveAttribute(
      "aria-current",
      "page",
    );
    expect(screen.getByText(/7d/i)).toBeInTheDocument();
    expect(screen.getByText("Maria Concurseira")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /sair/i })).toBeInTheDocument();
  });

  it("renderiza top-bar compacta e bottom-bar fixa no mobile (< 768px) e alterna dinamicamente", () => {
    const setDesktop = mockDesktopMatchMedia(false);

    renderShell("/");

    expect(screen.queryByRole("complementary", { name: /barra lateral/i })).not.toBeInTheDocument();
    const bottomNav = screen.getByRole("navigation", { name: /navegação mobile/i });
    expect(bottomNav).toHaveClass("fixed", "bottom-0");

    expect(screen.getAllByRole("link")).toHaveLength(5);
    expect(screen.getByRole("link", { name: /^hoje$/i })).toHaveAttribute("aria-current", "page");

    act(() => {
      setDesktop(true);
    });

    expect(screen.getByRole("complementary", { name: /barra lateral/i })).toBeInTheDocument();
    expect(screen.queryByRole("navigation", { name: /navegação mobile/i })).not.toBeInTheDocument();
  });
});
