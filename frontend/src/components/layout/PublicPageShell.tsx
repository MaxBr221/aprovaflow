import { BookOpen, Moon, Sun } from "lucide-react";
import type { ReactNode } from "react";
import { Link } from "react-router-dom";
import { useAuth } from "@/auth/AuthContext";
import { Button } from "@/components/ui/button";
import { BRAND_NAME } from "@/lib/brand";
import { useOptionalTheme } from "@/theme/ThemeContext";

export function PublicPageShell({ children }: { children: ReactNode }) {
  const { status } = useAuth();
  const themeContext = useOptionalTheme();
  const isDark = themeContext?.theme === "dark";

  const handleToggleTheme = () => {
    if (themeContext) {
      themeContext.toggleTheme();
      return;
    }
    const nextDark = !document.documentElement.classList.contains("dark");
    document.documentElement.classList.toggle("dark", nextDark);
  };

  return (
    <div className="flex min-h-screen flex-col bg-background text-foreground">
      <header className="sticky top-0 z-30 border-b border-border bg-background/95 backdrop-blur">
        <div className="mx-auto flex max-w-6xl items-center justify-between gap-4 px-4 py-3 sm:px-6">
          <Link to="/" className="flex items-center gap-2 font-bold tracking-tight">
            <BookOpen className="size-6 text-primary" aria-hidden="true" />
            <span className="text-lg">{BRAND_NAME}</span>
          </Link>

          <nav aria-label="Links públicos" className="hidden items-center gap-5 text-sm sm:flex">
            <Link to="/ajuda" className="text-muted-foreground transition-colors hover:text-foreground">
              Ajuda
            </Link>
            <Link to="/termos" className="text-muted-foreground transition-colors hover:text-foreground">
              Termos
            </Link>
            <Link to="/privacidade" className="text-muted-foreground transition-colors hover:text-foreground">
              Privacidade
            </Link>
          </nav>

          <div className="flex items-center gap-2">
            <Button
              type="button"
              variant="ghost"
              size="icon"
              aria-label="Alternar tema"
              title={isDark ? "Mudar para modo claro" : "Mudar para modo escuro"}
              onClick={handleToggleTheme}
              className="size-8"
            >
              {isDark ? (
                <Sun className="size-4 text-amber-400" aria-hidden="true" />
              ) : (
                <Moon className="size-4 text-muted-foreground" aria-hidden="true" />
              )}
            </Button>

            {status === "authenticated" ? (
              <Button asChild size="sm">
                <Link to="/">Abrir meu painel</Link>
              </Button>
            ) : (
              <>
                <Button asChild variant="ghost" size="sm">
                  <Link to="/login">Entrar</Link>
                </Button>
                <Button asChild size="sm">
                  <Link to="/register">Começar grátis</Link>
                </Button>
              </>
            )}
          </div>
        </div>
      </header>

      <main className="mx-auto w-full max-w-6xl flex-1 px-4 py-10 sm:px-6">{children}</main>

      <footer className="border-t border-border bg-muted/20">
        <div className="mx-auto flex max-w-6xl flex-col gap-3 px-4 py-6 text-xs text-muted-foreground sm:flex-row sm:items-center sm:justify-between sm:px-6">
          <p>
            © {new Date().getFullYear()} {BRAND_NAME}. Organização de estudos, editais e revisões inteligentes.
          </p>
          <div className="flex flex-wrap items-center gap-4">
            <Link to="/ajuda" className="hover:text-foreground hover:underline">
              Ajuda e Suporte
            </Link>
            <Link to="/termos" className="hover:text-foreground hover:underline">
              Termos de Uso
            </Link>
            <Link to="/privacidade" className="hover:text-foreground hover:underline">
              Política de Privacidade
            </Link>
          </div>
        </div>
      </footer>
    </div>
  );
}
