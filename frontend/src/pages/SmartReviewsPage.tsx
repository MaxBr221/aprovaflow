import { useEffect, useState } from "react";
import { CalendarClock, ExternalLink, Play, RefreshCw } from "lucide-react";
import { Link } from "react-router-dom";
import { Button } from "@/components/ui/button";
import { PageLoadingSkeleton } from "@/components/ui/PageLoadingSkeleton";
import { extractApiErrorMessage } from "@/lib/api";
import { cn } from "@/lib/utils";
import { isSafeExternalUrl } from "@/plans/types";
import { listReviews } from "@/study/reviewsApi";
import type { ReviewItem, ReviewStatus, ReviewsResponse } from "@/study/types";

const SEMAPHORE_TABS: ReadonlyArray<{
  status: ReviewStatus;
  label: string;
  countKey: "critical" | "attention" | "mastered";
  dotClass: string;
  activeTabClass: string;
  emptyText: string;
}> = [
  {
    status: "CRITICAL",
    label: "Crítico",
    countKey: "critical",
    dotClass: "bg-red-500",
    activeTabClass: "border-red-500 bg-red-500/10 text-red-700",
    emptyText: "Nenhum tópico em estado Crítico neste filtro.",
  },
  {
    status: "ATTENTION",
    label: "Atenção",
    countKey: "attention",
    dotClass: "bg-amber-500",
    activeTabClass: "border-amber-500 bg-amber-500/10 text-amber-800",
    emptyText: "Nenhum tópico em estado Atenção neste filtro.",
  },
  {
    status: "MASTERED",
    label: "Dominado",
    countKey: "mastered",
    dotClass: "bg-emerald-500",
    activeTabClass: "border-emerald-500 bg-emerald-500/10 text-emerald-700",
    emptyText: "Nenhum tópico em estado Dominado neste filtro.",
  },
];

function formatBrDate(isoDate: string): string {
  const parts = isoDate.split("-");
  if (parts.length !== 3) {
    return isoDate;
  }
  return `${parts[2]}/${parts[1]}/${parts[0]}`;
}

function formatAccuracyRate(accuracyRate: number | null): string {
  if (accuracyRate === null) {
    return "Sem questões";
  }
  return `${accuracyRate.toFixed(1).replace(".", ",")}%`;
}

export function SmartReviewsPage() {
  const [activeStatus, setActiveStatus] = useState<ReviewStatus>("CRITICAL");
  const [dueTodayOnly, setDueTodayOnly] = useState(false);
  const [data, setData] = useState<ReviewsResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  useEffect(() => {
    const controller = new AbortController();

    async function load() {
      try {
        setLoading(true);
        setErrorMessage(null);
        const response = await listReviews({ dueToday: dueTodayOnly }, controller.signal);
        if (!controller.signal.aborted) {
          setData(response);
        }
      } catch (err) {
        if (!controller.signal.aborted) {
          setErrorMessage(
            extractApiErrorMessage(err, "Não foi possível carregar as revisões inteligentes."),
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
  }, [dueTodayOnly]);

  const activeTabConfig =
    SEMAPHORE_TABS.find((tab) => tab.status === activeStatus) ?? SEMAPHORE_TABS[0];
  const activeItems: ReviewItem[] = data ? data.grouped[activeStatus] ?? [] : [];
  const totalScheduled = data
    ? data.counts.critical + data.counts.attention + data.counts.mastered
    : 0;

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div className="space-y-1">
          <h1 className="text-2xl font-bold tracking-tight">Revisões Inteligentes</h1>
          <p className="text-sm text-muted-foreground">
            Semáforo adaptativo baseado no seu aproveitamento em questões e data sugerida.
          </p>
        </div>

        <label className="inline-flex cursor-pointer items-center gap-2 rounded-lg border border-border px-3 py-2 text-sm font-medium">
          <input
            type="checkbox"
            checked={dueTodayOnly}
            onChange={(e) => setDueTodayOnly(e.target.checked)}
            className="size-4 rounded border-input accent-primary"
          />
          Somente para hoje / vencidas
        </label>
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
        <PageLoadingSkeleton label="Carregando agenda de revisões..." />
      ) : data && totalScheduled === 0 && !dueTodayOnly ? (
        <section className="space-y-4 rounded-xl border border-dashed border-border p-8 text-center">
          <RefreshCw className="mx-auto size-8 text-muted-foreground" aria-hidden="true" />
          <div className="space-y-1">
            <h2 className="text-lg font-semibold">Nenhuma revisão inteligente agendada ainda</h2>
            <p className="mx-auto max-w-md text-sm text-muted-foreground">
              Registre sua primeira sessão no cronômetro para calcular automaticamente sua próxima data de revisão.
            </p>
          </div>
          <Button asChild>
            <Link to="/foco">Iniciar sessão no Foco</Link>
          </Button>
        </section>
      ) : (
        <div className="space-y-4">
          <div
            role="tablist"
            aria-label="Semáforo de revisões"
            className="grid gap-3 sm:grid-cols-3"
          >
            {SEMAPHORE_TABS.map((tab) => {
              const isSelected = activeStatus === tab.status;
              const count = data ? data.counts[tab.countKey] : 0;
              return (
                <button
                  key={tab.status}
                  id={`review-tab-${tab.status}`}
                  type="button"
                  role="tab"
                  aria-selected={isSelected}
                  aria-controls={`review-panel-${tab.status}`}
                  onClick={() => setActiveStatus(tab.status)}
                  className={cn(
                    "flex items-center justify-between rounded-xl border px-4 py-3 text-left text-sm font-semibold transition-colors",
                    isSelected
                      ? tab.activeTabClass
                      : "border-border bg-background text-muted-foreground hover:bg-accent/50",
                  )}
                >
                  <span className="inline-flex items-center gap-2">
                    <span
                      className={cn("size-2.5 rounded-full", tab.dotClass)}
                      aria-hidden="true"
                    />
                    {tab.label}
                  </span>
                  <span className="rounded-full bg-background/80 px-2.5 py-0.5 text-xs font-bold text-foreground">
                    {count}
                  </span>
                </button>
              );
            })}
          </div>

          <section
            id={`review-panel-${activeTabConfig.status}`}
            role="tabpanel"
            aria-labelledby={`review-tab-${activeTabConfig.status}`}
            className="space-y-3"
          >
            {activeItems.length === 0 ? (
              <div className="rounded-xl border border-dashed border-border p-8 text-center text-sm text-muted-foreground">
                {activeTabConfig.emptyText}
              </div>
            ) : (
              <ul className="space-y-3">
                {activeItems.map((item) => (
                  <li
                    key={item.id}
                    className="flex flex-wrap items-center justify-between gap-4 rounded-xl border border-border p-4"
                  >
                    <div className="min-w-0 flex-1 space-y-1.5">
                      <div className="flex flex-wrap items-center gap-2 text-xs text-muted-foreground">
                        <span className="inline-flex items-center gap-1.5 font-medium text-foreground">
                          <span
                            className="size-2.5 rounded-full"
                            style={{ backgroundColor: item.subjectColorHex }}
                            aria-hidden="true"
                          />
                          {item.subjectName}
                        </span>
                        <span>•</span>
                        <span>{item.planName}</span>
                        {item.overdue && (
                          <span className="rounded-full bg-destructive/15 px-2 py-0.5 font-semibold text-destructive">
                            Atrasada
                          </span>
                        )}
                        {!item.overdue && item.dueToday && (
                          <span className="rounded-full bg-amber-500/15 px-2 py-0.5 font-semibold text-amber-800">
                            Para hoje
                          </span>
                        )}
                      </div>

                      <h2 className="text-base font-semibold tracking-tight">{item.topicName}</h2>

                      <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-muted-foreground">
                        <span>
                          Acerto:{" "}
                          <strong className="text-foreground">
                            {formatAccuracyRate(item.accuracyRate)}
                          </strong>
                        </span>
                        <span>
                          Total:{" "}
                          <strong className="text-foreground">
                            {item.totalQuestionsAttempted} questões
                          </strong>
                        </span>
                        <span className="inline-flex items-center gap-1">
                          <CalendarClock className="size-3.5" aria-hidden="true" />
                          Data sugerida:{" "}
                          <strong className="text-foreground">
                            {formatBrDate(item.nextReviewDate)}
                          </strong>
                        </span>
                      </div>
                    </div>

                    <div className="flex flex-wrap items-center gap-2">
                      {isSafeExternalUrl(item.externalQuestionsUrl) && (
                        <Button asChild size="sm" variant="outline">
                          <a
                            href={item.externalQuestionsUrl}
                            target="_blank"
                            rel="noopener noreferrer"
                          >
                            Caderno
                            <ExternalLink className="size-3.5" aria-hidden="true" />
                          </a>
                        </Button>
                      )}
                      <Button asChild size="sm">
                        <Link to={`/foco?topicId=${item.topicId}`}>
                          <Play className="size-3.5" aria-hidden="true" />
                          Revisar agora
                        </Link>
                      </Button>
                    </div>
                  </li>
                ))}
              </ul>
            )}
          </section>
        </div>
      )}
    </div>
  );
}
