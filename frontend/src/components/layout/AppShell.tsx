import {
  BarChart3,
  BookOpen,
  CalendarCheck2,
  Flame,
  LogOut,
  MailWarning,
  RefreshCw,
  Timer,
} from "lucide-react";
import { useState } from "react";
import { NavLink, Outlet, useLocation } from "react-router-dom";
import { resendVerification } from "@/auth/authApi";
import { useAuth } from "@/auth/AuthContext";
import { Button } from "@/components/ui/button";
import { extractApiErrorMessage } from "@/lib/api";
import { useMediaQuery } from "@/lib/useMediaQuery";
import { cn } from "@/lib/utils";
import { useOptionalFocusTimer } from "@/study/FocusTimerContext";
import { formatTimerDisplay } from "@/study/timer";

const NAV_ITEMS = [
  { to: "/", label: "Hoje", icon: CalendarCheck2, end: true },
  { to: "/editais", label: "Editais", icon: BookOpen, end: false },
  { to: "/foco", label: "Foco", icon: Timer, end: false },
  { to: "/revisoes", label: "Revisões", icon: RefreshCw, end: false },
  { to: "/desempenho", label: "Desempenho", icon: BarChart3, end: false },
] as const;

function EmailVerificationBanner({ email }: { email: string }) {
  const [isSending, setIsSending] = useState(false);
  const [feedback, setFeedback] = useState<string | null>(null);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  async function handleResend() {
    setIsSending(true);
    setFeedback(null);
    setErrorMessage(null);
    try {
      const response = await resendVerification();
      setFeedback(response.message);
    } catch (error) {
      setErrorMessage(
        extractApiErrorMessage(error, "Não foi possível reenviar a verificação agora."),
      );
    } finally {
      setIsSending(false);
    }
  }

  return (
    <div
      role="region"
      aria-label="Confirmação de e-mail"
      className="mb-6 flex flex-col gap-3 rounded-lg border border-amber-500/40 bg-amber-500/10 px-4 py-3 text-sm sm:flex-row sm:items-center sm:justify-between"
    >
      <div className="flex items-start gap-2.5">
        <MailWarning className="mt-0.5 size-4 shrink-0 text-amber-600" aria-hidden="true" />
        <div className="space-y-1">
          <p className="font-medium text-foreground">
            Confirme seu e-mail ({email}) para proteger seu cadastro e liberar recursos futuros.
          </p>
          {feedback && (
            <p role="status" className="text-xs text-emerald-700 dark:text-emerald-400">
              {feedback}
            </p>
          )}
          {errorMessage && (
            <p role="alert" className="text-xs text-destructive">
              {errorMessage}
            </p>
          )}
        </div>
      </div>
      <Button
        type="button"
        variant="outline"
        size="sm"
        className="shrink-0"
        disabled={isSending}
        onClick={handleResend}
      >
        {isSending ? "Enviando..." : "Reenviar verificação"}
      </Button>
    </div>
  );
}

export function AppShell() {
  const { user, logout } = useAuth();
  const focusTimer = useOptionalFocusTimer();
  const location = useLocation();
  const isDesktop = useMediaQuery("(min-width: 768px)");
  const isTimerActive =
    focusTimer !== null &&
    focusTimer.timerState.status !== "idle" &&
    location.pathname !== "/foco";

  if (isDesktop) {
    return (
      <div className="flex min-h-screen bg-background text-foreground">
        <aside
          aria-label="Barra lateral"
          className="sticky top-0 flex h-screen w-64 shrink-0 flex-col justify-between border-r border-border bg-background px-4 py-6"
        >
          <div className="space-y-8">
            <div className="flex items-center gap-2.5 px-2">
              <BookOpen className="size-6 text-primary" aria-hidden="true" />
              <span className="text-lg font-bold tracking-tight">AprovaFlow</span>
            </div>

            <nav aria-label="Navegação principal" className="flex flex-col gap-1">
              {NAV_ITEMS.map(({ to, label, icon: Icon, end }) => (
                <NavLink
                  key={to}
                  to={to}
                  end={end}
                  className={({ isActive }) =>
                    cn(
                      "inline-flex items-center gap-2.5 rounded-lg px-3 py-2 text-sm font-medium transition-colors",
                      isActive
                        ? "bg-primary text-primary-foreground"
                        : "text-muted-foreground hover:bg-accent hover:text-accent-foreground",
                    )
                  }
                >
                  <Icon className="size-4 shrink-0" aria-hidden="true" />
                  {label}
                </NavLink>
              ))}
            </nav>

            {isTimerActive && focusTimer && (
              <div
                role="status"
                aria-label="Cronômetro em andamento"
                className="flex items-center justify-between gap-2 rounded-lg border border-primary/30 bg-primary/10 px-3 py-2 text-xs"
              >
                <span className="truncate font-medium text-foreground">
                  {focusTimer.timerState.status === "paused" ? "Foco pausado" : "Foco ativo"}
                </span>
                <span className="font-mono font-bold tabular-nums text-primary">
                  {formatTimerDisplay(focusTimer.displayElapsedMs)}
                </span>
              </div>
            )}
          </div>

          <div className="space-y-3 border-t border-border pt-4">
            {user && (
              <div className="flex items-center justify-between gap-2 px-1 text-xs text-muted-foreground">
                <span className="truncate font-medium text-foreground">{user.name}</span>
                <span className="inline-flex shrink-0 items-center gap-1 font-semibold text-foreground">
                  <Flame className="size-3.5 text-amber-500" aria-hidden="true" />
                  {user.currentStreakDays}d
                </span>
              </div>
            )}
            <Button
              type="button"
              variant="outline"
              size="sm"
              className="w-full justify-start"
              onClick={logout}
            >
              <LogOut className="size-4" aria-hidden="true" />
              Sair
            </Button>
          </div>
        </aside>

        <main className="mx-auto w-full max-w-6xl flex-1 px-6 py-8">
          {user && user.emailVerified === false && (
            <EmailVerificationBanner email={user.email} />
          )}
          <Outlet />
        </main>
      </div>
    );
  }

  return (
    <div className="flex min-h-screen flex-col bg-background text-foreground">
      <header className="sticky top-0 z-30 border-b border-border bg-background/95 backdrop-blur">
        <div className="flex items-center justify-between gap-3 px-4 py-3">
          <div className="flex items-center gap-2">
            <BookOpen className="size-5 text-primary" aria-hidden="true" />
            <span className="text-base font-bold tracking-tight">AprovaFlow</span>
          </div>

          <div className="flex items-center gap-2.5">
            {isTimerActive && focusTimer && (
              <span
                role="status"
                aria-label="Cronômetro em andamento"
                className="inline-flex items-center gap-1 rounded-md border border-primary/30 bg-primary/10 px-2 py-0.5 font-mono text-xs font-semibold tabular-nums text-primary"
              >
                <Timer className="size-3" aria-hidden="true" />
                {formatTimerDisplay(focusTimer.displayElapsedMs)}
              </span>
            )}
            {user && (
              <div className="flex items-center gap-2 text-xs text-muted-foreground">
                <span className="inline-flex items-center gap-1 font-medium text-foreground">
                  <Flame className="size-3.5 text-amber-500" aria-hidden="true" />
                  {user.currentStreakDays}d
                </span>
                <span className="max-w-28 truncate">{user.name}</span>
              </div>
            )}
            <Button type="button" variant="outline" size="sm" onClick={logout}>
              <LogOut className="size-4" aria-hidden="true" />
              Sair
            </Button>
          </div>
        </div>
      </header>

      <main className="mx-auto w-full max-w-6xl flex-1 px-4 py-6 pb-24">
        {user && user.emailVerified === false && (
          <EmailVerificationBanner email={user.email} />
        )}
        <Outlet />
      </main>

      <nav
        aria-label="Navegação mobile"
        className="fixed inset-x-0 bottom-0 z-40 grid grid-cols-5 border-t border-border bg-background/95 backdrop-blur"
      >
        {NAV_ITEMS.map(({ to, label, icon: Icon, end }) => (
          <NavLink
            key={to}
            to={to}
            end={end}
            className={({ isActive }) =>
              cn(
                "flex flex-col items-center justify-center gap-1 py-2 text-[11px] font-medium transition-colors",
                isActive
                  ? "text-primary"
                  : "text-muted-foreground hover:text-foreground",
              )
            }
          >
            <Icon className="size-4 shrink-0" aria-hidden="true" />
            <span className="truncate">{label}</span>
          </NavLink>
        ))}
      </nav>
    </div>
  );
}
