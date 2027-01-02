import {
  BarChart3,
  BookOpen,
  CalendarCheck2,
  CalendarPlus,
  Crown,
  Flame,
  LifeBuoy,
  LogOut,
  MailWarning,
  Moon,
  Pause,
  Play,
  RefreshCw,
  Settings,
  ShieldCheck,
  Sun,
  Timer,
} from "lucide-react";
import { useEffect, useState, type ReactNode } from "react";
import { Link, NavLink, Outlet, useLocation, useNavigate } from "react-router-dom";
import { AccountSettingsModal } from "@/auth/AccountSettingsModal";
import { resendVerification } from "@/auth/authApi";
import { useAuth } from "@/auth/AuthContext";
import { Button } from "@/components/ui/button";
import { getDashboardToday } from "@/dashboard/dashboardApi";
import type { DashboardToday } from "@/dashboard/types";
import { extractApiErrorMessage } from "@/lib/api";
import { useMediaQuery } from "@/lib/useMediaQuery";
import { cn } from "@/lib/utils";
import { useOptionalFocusTimer } from "@/study/FocusTimerContext";
import { formatTimerDisplay } from "@/study/timer";
import { useOptionalTheme } from "@/theme/ThemeContext";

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
        <MailWarning className="mt-0.5 size-4 shrink-0 text-amber-600 dark:text-amber-400" aria-hidden="true" />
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

export function AppShell({ children }: { children?: ReactNode } = {}) {
  const { user, logout } = useAuth();
  const focusTimer = useOptionalFocusTimer();
  const themeContext = useOptionalTheme();
  const location = useLocation();
  const navigate = useNavigate();
  const isDesktop = useMediaQuery("(min-width: 768px)");
  const [accountOpen, setAccountOpen] = useState(false);
  const [quickToday, setQuickToday] = useState<DashboardToday | null>(null);

  useEffect(() => {
    if (!focusTimer || !user) {
      return;
    }
    const controller = new AbortController();
    void getDashboardToday(controller.signal)
      .then((res) => {
        if (!controller.signal.aborted) {
          setQuickToday(res);
        }
      })
      .catch(() => {
        // Quick launcher degrades cleanly when dashboard summary is unavailable.
      });
    return () => controller.abort();
  }, [focusTimer, user, location.pathname]);

  function handleQuickStartFocus() {
    if (!focusTimer) {
      navigate("/foco");
      return;
    }
    const next = quickToday?.nextTopic ?? null;
    if (next && quickToday?.activePlanId) {
      focusTimer.setActiveSelection({
        planId: quickToday.activePlanId,
        subjectId: next.subjectId,
        topicId: next.topicId,
        topicName: next.topicName,
      });
      focusTimer.start();
      navigate(`/foco?topicId=${next.topicId}`);
      return;
    }
    navigate("/foco");
  }

  const isTimerActive =
    focusTimer !== null &&
    focusTimer.timerState.status !== "idle" &&
    location.pathname !== "/foco";
  const isZenMode = Boolean(focusTimer?.zenMode && location.pathname === "/foco");

  const isDark = themeContext?.theme === "dark";
  const handleToggleTheme = () => {
    if (themeContext) {
      themeContext.toggleTheme();
      return;
    }
    const nextDark = !document.documentElement.classList.contains("dark");
    document.documentElement.classList.toggle("dark", nextDark);
  };

  if (isDesktop) {
    return (
      <div className="flex min-h-screen bg-background text-foreground">
        {!isZenMode && (
          <aside
            aria-label="Barra lateral"
            className="sticky top-0 flex h-screen w-64 shrink-0 flex-col justify-between border-r border-border bg-background px-4 py-6"
          >
          <div className="space-y-8">
            <div className="flex items-center justify-between gap-2 px-2">
              <div className="flex items-center gap-2.5">
                <BookOpen className="size-6 text-primary" aria-hidden="true" />
                <span className="text-lg font-bold tracking-tight">AprovaFlow</span>
              </div>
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
                        : "text-muted-foreground hover:bg-accent hover:text-foreground",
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
                <Link
                  to="/foco"
                  className="flex min-w-0 flex-1 items-center justify-between gap-2 hover:underline"
                >
                  <span className="truncate font-medium text-foreground">
                    {focusTimer.timerState.status === "paused" ? "Foco pausado" : "Foco ativo"}
                  </span>
                  <span className="font-mono font-bold tabular-nums text-primary">
                    {formatTimerDisplay(focusTimer.displayElapsedMs)}
                  </span>
                </Link>
                <button
                  type="button"
                  aria-label={
                    focusTimer.timerState.status === "paused"
                      ? "Retomar foco"
                      : "Pausar foco"
                  }
                  onClick={() =>
                    focusTimer.timerState.status === "paused"
                      ? focusTimer.resume()
                      : focusTimer.pause()
                  }
                  className="rounded p-1 text-primary hover:bg-primary/15"
                >
                  {focusTimer.timerState.status === "paused" ? (
                    <Play className="size-3.5" aria-hidden="true" />
                  ) : (
                    <Pause className="size-3.5" aria-hidden="true" />
                  )}
                </button>
              </div>
            )}

            {focusTimer &&
              focusTimer.timerState.status === "idle" &&
              location.pathname !== "/foco" && (
                <div
                  role="region"
                  aria-label="Barra rápida de foco"
                  className="space-y-1.5 rounded-lg border border-border bg-muted/30 p-2.5 text-xs"
                >
                  <button
                    type="button"
                    aria-label="Iniciar próximo tópico no Foco"
                    onClick={handleQuickStartFocus}
                    className="flex w-full items-center gap-2 rounded-md bg-primary px-2.5 py-1.5 text-left font-medium text-primary-foreground transition-opacity hover:opacity-90"
                  >
                    <Play className="size-3.5 shrink-0" aria-hidden="true" />
                    <span className="truncate">
                      {quickToday?.nextTopic
                        ? `Focar: ${quickToday.nextTopic.topicName}`
                        : "Iniciar Foco"}
                    </span>
                  </button>
                  <button
                    type="button"
                    aria-label="Registrar estudo manual"
                    onClick={() => navigate("/foco?mode=manual")}
                    className="flex w-full items-center gap-1.5 rounded-md px-2 py-1 text-[11px] font-medium text-muted-foreground hover:bg-accent hover:text-foreground"
                  >
                    <CalendarPlus className="size-3.5 shrink-0" aria-hidden="true" />
                    <span>+ Estudo manual</span>
                  </button>
                </div>
              )}
          </div>

          <div className="space-y-2.5 border-t border-border pt-4">
            {user && (
              <div className="space-y-2 px-1">
                <div className="flex items-center justify-between gap-2 text-xs text-muted-foreground">
                  <div className="flex min-w-0 items-center gap-1.5">
                    <span className="truncate font-medium text-foreground">{user.name}</span>
                    <span
                      className={cn(
                        "shrink-0 rounded px-1.5 py-0.5 text-[10px] font-semibold",
                        user.planType === "PRO"
                          ? "bg-amber-500/15 text-amber-700 dark:text-amber-300"
                          : "bg-secondary text-secondary-foreground",
                      )}
                    >
                      {user.planType}
                    </span>
                  </div>
                  <span className="inline-flex shrink-0 items-center gap-1 font-semibold text-foreground">
                    <Flame className="size-3.5 text-amber-500" aria-hidden="true" />
                    {user.currentStreakDays}d
                  </span>
                </div>

                <Button
                  type="button"
                  variant="ghost"
                  size="sm"
                  className="h-8 w-full justify-start px-2 text-xs"
                  onClick={() => setAccountOpen(true)}
                >
                  <Settings className="size-3.5" aria-hidden="true" />
                  Conta e meta semanal
                </Button>

                <Button
                  type="button"
                  variant="ghost"
                  size="sm"
                  className="h-8 w-full justify-start px-2 text-xs"
                  onClick={() => navigate("/planos")}
                >
                  <Crown className="size-3.5 text-amber-500" aria-hidden="true" />
                  Assinatura Pro
                </Button>

                <Button
                  type="button"
                  variant="ghost"
                  size="sm"
                  className="h-8 w-full justify-start px-2 text-xs"
                  onClick={() => navigate("/ajuda")}
                >
                  <LifeBuoy className="size-3.5 text-primary" aria-hidden="true" />
                  Ajuda e suporte
                </Button>

                {user.isAdmin && (
                  <Button
                    type="button"
                    variant="ghost"
                    size="sm"
                    className="h-8 w-full justify-start px-2 text-xs text-emerald-700 dark:text-emerald-400"
                    onClick={() => navigate("/admin")}
                  >
                    <ShieldCheck className="size-3.5" aria-hidden="true" />
                    Painel Admin
                  </Button>
                )}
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
        )}

        <main
          className={cn(
            "mx-auto w-full flex-1",
            isZenMode ? "max-w-4xl px-4 py-6" : "max-w-6xl px-6 py-8",
          )}
        >
          {!isZenMode && user && user.emailVerified === false && (
            <EmailVerificationBanner email={user.email} />
          )}
          {children ?? <Outlet />}
        </main>

        <AccountSettingsModal open={accountOpen} onClose={() => setAccountOpen(false)} />
      </div>
    );
  }

  return (
    <div className="flex min-h-screen flex-col bg-background text-foreground">
      {!isZenMode && (
        <header className="sticky top-0 z-30 border-b border-border bg-background/95 backdrop-blur">
        <div className="flex items-center justify-between gap-3 px-4 py-3">
          <div className="flex items-center gap-2">
            <BookOpen className="size-5 text-primary" aria-hidden="true" />
            <span className="text-base font-bold tracking-tight">AprovaFlow</span>
          </div>

          <div className="flex items-center gap-2">
            {isTimerActive && focusTimer ? (
              <div
                role="status"
                aria-label="Cronômetro em andamento"
                className="inline-flex items-center gap-1 rounded-md border border-primary/30 bg-primary/10 px-2 py-0.5 font-mono text-xs font-semibold tabular-nums text-primary"
              >
                <Link to="/foco" className="inline-flex items-center gap-1 hover:underline">
                  <Timer className="size-3" aria-hidden="true" />
                  {formatTimerDisplay(focusTimer.displayElapsedMs)}
                </Link>
                <button
                  type="button"
                  aria-label={
                    focusTimer.timerState.status === "paused"
                      ? "Retomar foco"
                      : "Pausar foco"
                  }
                  onClick={() =>
                    focusTimer.timerState.status === "paused"
                      ? focusTimer.resume()
                      : focusTimer.pause()
                  }
                  className="rounded p-0.5 hover:bg-primary/15"
                >
                  {focusTimer.timerState.status === "paused" ? (
                    <Play className="size-3" aria-hidden="true" />
                  ) : (
                    <Pause className="size-3" aria-hidden="true" />
                  )}
                </button>
              </div>
            ) : (
              focusTimer &&
              location.pathname !== "/foco" && (
                <div className="flex items-center gap-1">
                  <Button
                    type="button"
                    size="icon"
                    variant="default"
                    aria-label="Iniciar próximo tópico no Foco"
                    onClick={handleQuickStartFocus}
                    className="size-8"
                  >
                    <Play className="size-3.5" aria-hidden="true" />
                  </Button>
                  <Button
                    type="button"
                    size="icon"
                    variant="ghost"
                    aria-label="Registrar estudo manual"
                    onClick={() => navigate("/foco?mode=manual")}
                    className="size-8"
                  >
                    <CalendarPlus className="size-4" aria-hidden="true" />
                  </Button>
                </div>
              )
            )}
            <Button
              type="button"
              variant="ghost"
              size="icon"
              aria-label="Assinatura Pro"
              onClick={() => navigate("/planos")}
              className="size-8"
            >
              <Crown className="size-4 text-amber-500" aria-hidden="true" />
            </Button>
            <Button
              type="button"
              variant="ghost"
              size="icon"
              aria-label="Ajuda e suporte"
              onClick={() => navigate("/ajuda")}
              className="size-8"
            >
              <LifeBuoy className="size-4 text-primary" aria-hidden="true" />
            </Button>
            {user?.isAdmin && (
              <Button
                type="button"
                variant="ghost"
                size="icon"
                aria-label="Painel Admin"
                onClick={() => navigate("/admin")}
                className="size-8"
              >
                <ShieldCheck
                  className="size-4 text-emerald-600 dark:text-emerald-400"
                  aria-hidden="true"
                />
              </Button>
            )}
            <Button
              type="button"
              variant="ghost"
              size="icon"
              aria-label="Alternar tema"
              onClick={handleToggleTheme}
              className="size-8"
            >
              {isDark ? (
                <Sun className="size-4 text-amber-400" aria-hidden="true" />
              ) : (
                <Moon className="size-4 text-muted-foreground" aria-hidden="true" />
              )}
            </Button>
            {user && (
              <div className="flex items-center gap-2 text-xs text-muted-foreground">
                <span className="inline-flex items-center gap-1 font-medium text-foreground">
                  <Flame className="size-3.5 text-amber-500" aria-hidden="true" />
                  {user.currentStreakDays}d
                </span>
                <button
                  type="button"
                  onClick={() => setAccountOpen(true)}
                  className="max-w-28 truncate font-medium text-foreground hover:underline"
                  title="Configurar conta e meta semanal"
                >
                  {user.name}
                </button>
              </div>
            )}
            <Button type="button" variant="outline" size="sm" onClick={logout}>
              <LogOut className="size-4" aria-hidden="true" />
              Sair
            </Button>
          </div>
        </div>
        </header>
      )}

      <main
        className={cn(
          "mx-auto w-full flex-1",
          isZenMode ? "max-w-4xl px-4 py-6" : "max-w-6xl px-4 py-6 pb-24",
        )}
      >
        {!isZenMode && user && user.emailVerified === false && (
          <EmailVerificationBanner email={user.email} />
        )}
        {children ?? <Outlet />}
      </main>

      {!isZenMode && (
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
      )}

      <AccountSettingsModal open={accountOpen} onClose={() => setAccountOpen(false)} />
    </div>
  );
}
