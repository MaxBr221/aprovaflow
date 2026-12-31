import { useEffect, useState } from "react";
import {
  AlertCircle,
  BookOpen,
  CalendarClock,
  CheckCircle2,
  Clock,
  ExternalLink,
  Flame,
  Pencil,
  Play,
  RefreshCw,
  Target,
  Zap,
} from "lucide-react";
import { Link } from "react-router-dom";
import { AccountSettingsModal } from "@/auth/AccountSettingsModal";
import { useAuth } from "@/auth/AuthContext";
import { Button } from "@/components/ui/button";
import { PageLoadingSkeleton } from "@/components/ui/PageLoadingSkeleton";
import { getDashboardToday } from "@/dashboard/dashboardApi";
import type { DashboardToday } from "@/dashboard/types";
import { extractApiErrorMessage } from "@/lib/api";
import { readUserStorage, writeUserStorage } from "@/lib/persistedState";
import { isSafeExternalUrl } from "@/plans/types";

function formatShortBrDate(isoDate: string): string {
  const parts = isoDate.split("-");
  if (parts.length !== 3) {
    return isoDate;
  }
  return `${parts[2]}/${parts[1]}/${parts[0]}`;
}

function formatWeeklyHours(minutes: number): string {
  return (minutes / 60).toFixed(1).replace(".", ",");
}

type TodayTimeBudget = "30m" | "1h" | "2h";
type TodayEnergyLevel = "LEVE" | "NORMAL" | "TURBO";

const TODAY_TIME_OPTIONS: ReadonlyArray<{
  value: TodayTimeBudget;
  label: string;
}> = [
  { value: "30m", label: "30 min" },
  { value: "1h", label: "1 hora" },
  { value: "2h", label: "2h+" },
];

const TODAY_ENERGY_OPTIONS: ReadonlyArray<{
  value: TodayEnergyLevel;
  label: string;
}> = [
  { value: "LEVE", label: "Leve" },
  { value: "NORMAL", label: "Normal" },
  { value: "TURBO", label: "Turbo" },
];

function buildEnergyPlanRecommendation(
  timeBudget: TodayTimeBudget,
  energy: TodayEnergyLevel,
  data: DashboardToday,
): { title: string; summary: string } {
  const topicName = data.nextTopic?.topicName ?? "seu tópico da fila";
  const subjectName = data.nextTopic?.subjectName
    ? `${data.nextTopic.subjectName} (${topicName})`
    : topicName;
  const reviewsText =
    data.dueReviewsCount > 0
      ? `${data.dueReviewsCount} ${data.dueReviewsCount === 1 ? "revisão vencida" : "revisões pendentes"}`
      : "suas fichas do Caderno de Erros";

  if (timeBudget === "30m") {
    if (energy === "LEVE") {
      return {
        title: "Modo Sprint Leve (30 min)",
        summary: `Dia corrido ou cansado? Faça 20 min de leitura/questões leves em ${subjectName} e 10 min revisando erros sem pressão.`,
      };
    }
    if (energy === "TURBO") {
      return {
        title: "Modo Sprint Turbo (30 min)",
        summary: `Ataque direto com 15 questões cronometradas de ${subjectName} para manter a ofensiva ativa em ritmo máximo.`,
      };
    }
    return {
      title: "Modo Tiro Curto (30 min)",
      summary: `Reserve 20 min para avançar em ${subjectName} e 10 min para limpar ${reviewsText}.`,
    };
  }

  if (timeBudget === "2h") {
    if (energy === "TURBO") {
      return {
        title: "Modo Bloco Turbo (2h+)",
        summary: `Energia no auge: faça 70 min de avanço profundo em ${subjectName}, zere ${reviewsText} (30 min) e finalize com bateria de questões cronometrada.`,
      };
    }
    if (energy === "LEVE") {
      return {
        title: "Modo Fundo Constante (2h+)",
        summary: `Alterne blocos de 35 min + pausas de 10 min entre ${subjectName} e ${reviewsText} para sustentar o foco até o fim sem fadiga.`,
      };
    }
    return {
      title: "Modo Sessão Completa (2h+)",
      summary: `Divida em 60 min em ${subjectName}, 30 min em ${reviewsText} e 30 min de questões de fixação.`,
    };
  }

  if (energy === "LEVE") {
    return {
      title: "Modo Ritmo Suave (1 hora)",
      summary: `Foque 40 min sem pressa em ${subjectName} e feche com 20 min de revisão ativa de ${reviewsText}.`,
    };
  }
  if (energy === "TURBO") {
    return {
      title: "Modo Alta Performance (1 hora)",
      summary: `Pomodoro 50/10 focado em ${subjectName} com meta de 25+ questões e registro no Caderno de Erros.`,
    };
  }
  return {
    title: "Modo Padrão Equilibrado (1 hora)",
    summary: `Execute 40 min no próximo tópico da fila (${subjectName}) e 20 min em ${reviewsText}.`,
  };
}

export function TodayPage() {
  const { user } = useAuth();
  const initialPrefs = readUserStorage<{
    timeBudget?: TodayTimeBudget;
    energyLevel?: TodayEnergyLevel;
  }>("today_prefs", user?.id);
  const [data, setData] = useState<DashboardToday | null>(null);
  const [loading, setLoading] = useState(true);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [goalModalOpen, setGoalModalOpen] = useState(false);
  const [timeBudget, setTimeBudget] = useState<TodayTimeBudget>(() =>
    initialPrefs?.timeBudget === "30m" || initialPrefs?.timeBudget === "2h"
      ? initialPrefs.timeBudget
      : "1h",
  );
  const [energyLevel, setEnergyLevel] = useState<TodayEnergyLevel>(() =>
    initialPrefs?.energyLevel === "LEVE" || initialPrefs?.energyLevel === "TURBO"
      ? initialPrefs.energyLevel
      : "NORMAL",
  );

  useEffect(() => {
    if (!user?.id) {
      return;
    }
    writeUserStorage("today_prefs", user.id, { timeBudget, energyLevel });
  }, [user?.id, timeBudget, energyLevel]);

  useEffect(() => {
    const controller = new AbortController();

    async function load() {
      try {
        setLoading(true);
        setErrorMessage(null);
        const response = await getDashboardToday(controller.signal);
        if (!controller.signal.aborted) {
          setData(response);
        }
      } catch (err) {
        if (!controller.signal.aborted) {
          setErrorMessage(
            extractApiErrorMessage(err, "Não foi possível carregar o resumo de hoje."),
          );
        }
      } finally {
        if (!controller.signal.aborted) {
          setLoading(false);
        }
      }
    }

    void load();
    return () => controller.abort();
  }, []);

  const goalPercentage =
    data && data.weeklyGoalMinutes > 0
      ? Math.round((data.weeklyStudiedMinutes / data.weeklyGoalMinutes) * 100)
      : 0;
  const barWidthPercentage = Math.min(100, Math.max(0, goalPercentage));

  return (
    <div className="space-y-6">
      <div className="space-y-1">
        <h1 className="text-2xl font-bold tracking-tight">Hoje</h1>
        <p className="text-sm text-muted-foreground">
          Seu próximo passo no ciclo de estudos, revisões do dia e ritmo da semana.
        </p>
      </div>

      {errorMessage && (
        <div
          role="alert"
          className="rounded-lg border border-destructive/40 bg-destructive/10 px-4 py-3 text-sm text-destructive"
        >
          {errorMessage}
        </div>
      )}

      {loading && !data ? (
        <PageLoadingSkeleton label="Carregando painel de hoje..." />
      ) : (
        data && (
          <div className="space-y-6">
            {data.dueReviewsCount > 0 ? (
              <div
                role="region"
                aria-label="Alerta de revisões"
                className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-amber-500/40 bg-amber-500/10 px-4 py-3"
              >
                <div className="flex items-center gap-2.5 text-sm">
                  <AlertCircle className="size-5 shrink-0 text-amber-600" aria-hidden="true" />
                  <span className="font-medium text-foreground">
                    {data.dueReviewsCount === 1
                      ? "1 revisão para hoje"
                      : `${data.dueReviewsCount} revisões para hoje`}
                  </span>
                </div>
                <Button asChild size="sm" variant="outline">
                  <Link to="/revisoes">Ir para Revisões</Link>
                </Button>
              </div>
            ) : (
              <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-border bg-secondary/30 px-4 py-3 text-sm">
                <div className="flex items-center gap-2.5 text-muted-foreground">
                  <RefreshCw className="size-4 shrink-0" aria-hidden="true" />
                  <span>Nenhuma revisão pendente para hoje.</span>
                </div>
                <Link to="/revisoes" className="text-xs font-medium text-primary hover:underline">
                  Ver agenda
                </Link>
              </div>
            )}

            <div className="grid gap-6 lg:grid-cols-12">
              <section
                aria-label="Próximo da Fila"
                className="flex flex-col justify-between space-y-5 rounded-xl border border-border p-6 lg:col-span-7"
              >
                <div className="space-y-3">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <h2 className="text-lg font-semibold tracking-tight">Próximo da Fila</h2>
                    {data.activePlanName && (
                      <span className="rounded-full bg-secondary px-2.5 py-0.5 text-xs font-medium text-secondary-foreground">
                        {data.activePlanName}
                      </span>
                    )}
                  </div>

                  {!data.hasActivePlan ? (
                    <div className="space-y-3 pt-2">
                      <BookOpen className="size-7 text-muted-foreground" aria-hidden="true" />
                      <p className="text-sm font-medium text-foreground">
                        Nenhum edital ativo configurado
                      </p>
                      <p className="text-sm text-muted-foreground">
                        Crie ou ative um edital com suas matérias e tópicos para receber a recomendação automática da fila.
                      </p>
                      <Button asChild>
                        <Link to="/editais">Configurar meu edital</Link>
                      </Button>
                    </div>
                  ) : !data.nextTopic ? (
                    <div className="space-y-3 pt-2">
                      <CheckCircle2 className="size-7 text-emerald-600" aria-hidden="true" />
                      <p className="text-sm font-medium text-foreground">
                        Todos os tópicos do edital ativo foram concluídos!
                      </p>
                      <p className="text-sm text-muted-foreground">
                        Adicione novos tópicos em Meus Editais ou faça uma sessão de revisão no Foco.
                      </p>
                      <div className="flex flex-wrap gap-2">
                        <Button asChild variant="outline" size="sm">
                          <Link to="/editais">Gerenciar edital</Link>
                        </Button>
                        <Button asChild size="sm">
                          <Link to="/foco">Estudar no Foco</Link>
                        </Button>
                      </div>
                    </div>
                  ) : (
                    <div className="space-y-3 pt-1">
                      <div className="inline-flex items-center gap-2 rounded-full border border-border px-3 py-1 text-xs font-medium">
                        <span
                          className="size-2.5 rounded-full"
                          style={{ backgroundColor: data.nextTopic.subjectColorHex }}
                          aria-hidden="true"
                        />
                        {data.nextTopic.subjectName}
                      </div>

                      <p className="text-xl font-bold tracking-tight">
                        {data.nextTopic.topicName}
                      </p>
                    </div>
                  )}
                </div>

                {data.hasActivePlan && data.nextTopic && (
                  <div className="flex flex-wrap items-center gap-3 pt-2">
                    <Button asChild size="lg">
                      <Link to={`/foco?topicId=${data.nextTopic.topicId}`}>
                        <Play className="size-4" aria-hidden="true" />
                        Iniciar Estudo
                      </Link>
                    </Button>

                    {isSafeExternalUrl(data.nextTopic.externalQuestionsUrl) && (
                      <Button asChild size="lg" variant="outline">
                        <a
                          href={data.nextTopic.externalQuestionsUrl}
                          target="_blank"
                          rel="noopener noreferrer"
                        >
                          Abrir Caderno
                          <ExternalLink className="size-4" aria-hidden="true" />
                        </a>
                      </Button>
                    )}
                  </div>
                )}
              </section>

              <div className="space-y-4 lg:col-span-5">
                <section
                  aria-label="Progresso da meta semanal"
                  className="space-y-3 rounded-xl border border-border p-5"
                >
                  <div className="flex items-center justify-between gap-2">
                    <span className="inline-flex items-center gap-2 text-sm font-semibold">
                      <Target className="size-4 text-primary" aria-hidden="true" />
                      Meta semanal
                    </span>
                    <div className="flex items-center gap-2">
                      <span className="text-xs font-semibold text-muted-foreground">
                        {goalPercentage}%
                      </span>
                      <Button
                        type="button"
                        size="sm"
                        variant="ghost"
                        className="h-7 px-2 text-xs"
                        onClick={() => setGoalModalOpen(true)}
                      >
                        <Pencil className="size-3" aria-hidden="true" />
                        Editar meta
                      </Button>
                    </div>
                  </div>

                  <div
                    role="progressbar"
                    aria-label="Meta semanal"
                    aria-valuemin={0}
                    aria-valuemax={data.weeklyGoalMinutes}
                    aria-valuenow={data.weeklyStudiedMinutes}
                    className="h-3 w-full overflow-hidden rounded-full bg-secondary"
                  >
                    <div
                      className="h-full rounded-full bg-primary transition-all"
                      style={{ width: `${barWidthPercentage}%` }}
                    />
                  </div>

                  <p className="text-xs text-muted-foreground">
                    {data.weeklyStudiedMinutes} de {data.weeklyGoalMinutes} min na semana
                  </p>
                </section>

                <section
                  aria-label="Ofensiva de estudos"
                  className="flex items-center justify-between rounded-xl border border-border p-5"
                >
                  <div className="space-y-1">
                    <span className="text-sm font-semibold">Ofensiva</span>
                    <p className="text-2xl font-bold tracking-tight">
                      {data.currentStreakDays}{" "}
                      {data.currentStreakDays === 1 ? "dia seguido" : "dias seguidos"}
                    </p>
                  </div>
                  <div className="rounded-full bg-amber-500/15 p-3">
                    <Flame className="size-6 text-amber-500" aria-hidden="true" />
                  </div>
                </section>
              </div>
            </div>

            {data.hasActivePlan && (() => {
              const plan = buildEnergyPlanRecommendation(timeBudget, energyLevel, data);
              return (
                <section
                  aria-label="Modo Tempo e Energia"
                  className="space-y-4 rounded-xl border border-border p-5"
                >
                  <div className="flex flex-wrap items-start justify-between gap-3">
                    <div className="space-y-1">
                      <div className="flex items-center gap-2">
                        <Zap className="size-4 text-amber-500" aria-hidden="true" />
                        <h2 className="text-sm font-semibold">Tempo e Energia Hoje</h2>
                      </div>
                      <p className="text-xs text-muted-foreground">
                        Ajuste sua estratégia para não quebrar a constância mesmo em dias corridos.
                      </p>
                    </div>

                    <div className="flex flex-wrap items-center gap-3">
                      <div
                        role="group"
                        aria-label="Tempo disponível hoje"
                        className="inline-flex items-center gap-1 rounded-lg border border-border bg-muted/40 p-0.5"
                      >
                        <Clock className="ml-1.5 size-3.5 text-muted-foreground" aria-hidden="true" />
                        {TODAY_TIME_OPTIONS.map((option) => (
                          <button
                            key={option.value}
                            type="button"
                            aria-pressed={timeBudget === option.value}
                            onClick={() => setTimeBudget(option.value)}
                            className={
                              timeBudget === option.value
                                ? "rounded-md bg-background px-2.5 py-1 text-xs font-medium text-foreground shadow-xs"
                                : "rounded-md px-2.5 py-1 text-xs font-medium text-muted-foreground hover:text-foreground"
                            }
                          >
                            {option.label}
                          </button>
                        ))}
                      </div>

                      <div
                        role="group"
                        aria-label="Energia atual"
                        className="inline-flex items-center gap-1 rounded-lg border border-border bg-muted/40 p-0.5"
                      >
                        {TODAY_ENERGY_OPTIONS.map((option) => (
                          <button
                            key={option.value}
                            type="button"
                            aria-pressed={energyLevel === option.value}
                            onClick={() => setEnergyLevel(option.value)}
                            className={
                              energyLevel === option.value
                                ? "rounded-md bg-background px-2.5 py-1 text-xs font-medium text-foreground shadow-xs"
                                : "rounded-md px-2.5 py-1 text-xs font-medium text-muted-foreground hover:text-foreground"
                            }
                          >
                            {option.label}
                          </button>
                        ))}
                      </div>
                    </div>
                  </div>

                  <div className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-border/80 bg-muted/20 p-4">
                    <div className="space-y-1">
                      <p className="text-sm font-semibold text-foreground">{plan.title}</p>
                      <p className="text-xs text-muted-foreground">{plan.summary}</p>
                    </div>
                    {data.nextTopic && (
                      <Button asChild size="sm" variant="outline">
                        <Link to={`/foco?topicId=${data.nextTopic.topicId}`}>
                          <Play className="size-3.5" aria-hidden="true" />
                          Executar bloco
                        </Link>
                      </Button>
                    )}
                  </div>
                </section>
              );
            })()}

            {data.hasActivePlan && data.examProjection && (
              <section
                aria-label="Projeção até a prova"
                className="space-y-3 rounded-xl border border-border p-5"
              >
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="flex items-center gap-2">
                    <CalendarClock className="size-4 text-primary" aria-hidden="true" />
                    <h2 className="text-sm font-semibold">Projeção até a prova</h2>
                  </div>

                  {data.examProjection.paceStatus === "ON_TRACK" && (
                    <span className="rounded-full border border-emerald-500/30 bg-emerald-500/10 px-2.5 py-0.5 text-xs font-medium text-emerald-700 dark:text-emerald-300">
                      Ritmo em dia até a prova
                    </span>
                  )}
                  {data.examProjection.paceStatus === "BEHIND" && (
                    <span className="rounded-full border border-amber-500/30 bg-amber-500/10 px-2.5 py-0.5 text-xs font-medium text-amber-800 dark:text-amber-300">
                      Ritmo precisa acelerar
                    </span>
                  )}
                  {data.examProjection.paceStatus === "COMPLETED" && (
                    <span className="rounded-full border border-emerald-500/30 bg-emerald-500/10 px-2.5 py-0.5 text-xs font-medium text-emerald-700 dark:text-emerald-300">
                      Edital concluído
                    </span>
                  )}
                </div>

                <div className="h-2 w-full overflow-hidden rounded-full bg-secondary">
                  <div
                    className="h-full rounded-full bg-emerald-500 transition-all"
                    style={{
                      width: `${Math.min(100, Math.max(0, data.examProjection.completionPercentage))}%`,
                    }}
                  />
                </div>

                <div className="flex flex-wrap items-center justify-between gap-3 text-xs text-muted-foreground">
                  <span>
                    <strong className="text-foreground">
                      {data.examProjection.completedTopicsCount} de{" "}
                      {data.examProjection.totalTopicsCount} tópicos (
                      {data.examProjection.completionPercentage}%)
                    </strong>{" "}
                    concluídos
                  </span>

                  <div className="flex flex-wrap items-center gap-x-4 gap-y-1">
                    {data.examProjection.examDate &&
                      data.examProjection.daysUntilExam !== null &&
                      data.examProjection.daysUntilExam >= 0 && (
                        <span>
                          {data.examProjection.daysUntilExam === 0
                            ? "Prova hoje"
                            : `Faltam ${data.examProjection.daysUntilExam} dias (${formatShortBrDate(data.examProjection.examDate)})`}
                        </span>
                      )}

                    {data.examProjection.projectedCompletionDate &&
                      data.examProjection.pendingTopicsCount > 0 && (
                        <span>
                          Conclusão estimada:{" "}
                          <strong className="text-foreground">
                            {formatShortBrDate(data.examProjection.projectedCompletionDate)}
                          </strong>{" "}
                          ({data.examProjection.estimatedDaysToFinish}d no ritmo atual)
                        </span>
                      )}

                    {data.examProjection.paceStatus === "BEHIND" &&
                      data.examProjection.requiredMinutesPerWeek !== null && (
                        <span className="font-medium text-amber-800 dark:text-amber-300">
                          Meta recomendada:{" "}
                          {formatWeeklyHours(data.examProjection.requiredMinutesPerWeek)} h/sem
                        </span>
                      )}

                    {data.examProjection.paceStatus === "NO_EXAM_DATE" && (
                      <Link to="/editais" className="font-medium text-primary hover:underline">
                        Definir data da prova
                      </Link>
                    )}
                  </div>
                </div>
              </section>
            )}
          </div>
        )
      )}

      <AccountSettingsModal
        open={goalModalOpen}
        onClose={() => setGoalModalOpen(false)}
        onGoalUpdated={(nextGoalMinutes) =>
          setData((prev) => (prev ? { ...prev, weeklyGoalMinutes: nextGoalMinutes } : prev))
        }
      />
    </div>
  );
}
