import { useEffect, useState } from "react";
import {
  AlertCircle,
  BookOpen,
  CheckCircle2,
  ExternalLink,
  Flame,
  Play,
  RefreshCw,
  Target,
} from "lucide-react";
import { Link } from "react-router-dom";
import { Button } from "@/components/ui/button";
import { PageLoadingSkeleton } from "@/components/ui/PageLoadingSkeleton";
import { getDashboardToday } from "@/dashboard/dashboardApi";
import type { DashboardToday } from "@/dashboard/types";
import { extractApiErrorMessage } from "@/lib/api";
import { isSafeExternalUrl } from "@/plans/types";

export function TodayPage() {
  const [data, setData] = useState<DashboardToday | null>(null);
  const [loading, setLoading] = useState(true);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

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
                    <span className="text-xs font-semibold text-muted-foreground">
                      {goalPercentage}%
                    </span>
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
          </div>
        )
      )}
    </div>
  );
}
