import { useState } from "react";
import { Sparkles } from "lucide-react";
import { generateTacticalPlan } from "@/ai/aiApi";
import { getAiAnalysisBlockState } from "@/ai/aiQuotaHelpers";
import type { AiQuotaSummary, TacticalPlan } from "@/ai/types";
import { AiAnalysisQuotaBar } from "@/components/ai/AiAnalysisQuotaBar";
import { Button } from "@/components/ui/button";
import type { AnalyticsRangeQuery } from "@/dashboard/types";
import { extractApiErrorMessage } from "@/lib/api";

interface AiTacticalCopilotPanelProps {
  range: AnalyticsRangeQuery;
  loadingAnalytics: boolean;
  analyticsError: boolean;
  hasStudySessions: boolean;
  quota: AiQuotaSummary | null;
  quotaLoadFailed: boolean;
  startingCheckout: boolean;
  onUpgradeToPro: () => void;
  onQuotaUpdated: () => Promise<void>;
}

export function AiTacticalCopilotPanel({
  range,
  loadingAnalytics,
  analyticsError,
  hasStudySessions,
  quota,
  quotaLoadFailed,
  startingCheckout,
  onUpgradeToPro,
  onQuotaUpdated,
}: AiTacticalCopilotPanelProps) {
  const [plansByRange, setPlansByRange] = useState<
    Partial<Record<AnalyticsRangeQuery, TacticalPlan>>
  >({});
  const [generating, setGenerating] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  const prerequisiteReason = loadingAnalytics
    ? "Carregando métricas do período para habilitar o copiloto..."
    : analyticsError
      ? "Carregue suas métricas de desempenho antes de gerar o roteiro tático."
      : !hasStudySessions
        ? "Registre ao menos uma sessão no período para gerar seu plano tático com IA."
        : null;

  const blockState = getAiAnalysisBlockState(quota, prerequisiteReason, quotaLoadFailed);
  const currentPlan = plansByRange[range] ?? null;

  async function handleGeneratePlan() {
    if (!blockState.canGenerate || generating || currentPlan !== null) {
      return;
    }

    setGenerating(true);
    setErrorMessage(null);
    try {
      const plan = await generateTacticalPlan(range);
      setPlansByRange((prev) => ({ ...prev, [range]: plan }));
      await onQuotaUpdated();
    } catch (err) {
      setErrorMessage(
        extractApiErrorMessage(err, "Não foi possível gerar seu plano tático com IA."),
      );
    } finally {
      setGenerating(false);
    }
  }

  return (
    <section
      role="region"
      aria-label="Copiloto Tático com IA"
      className="rounded-xl border border-border p-5 space-y-4"
    >
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h2 className="flex items-center gap-2 text-base font-semibold tracking-tight">
            <Sparkles className="size-4 text-primary" aria-hidden="true" />
            Copiloto Tático com IA
          </h2>
          <p className="text-xs text-muted-foreground">
            Cruza ranking de matérias, tópicos críticos, ritmo, fadiga e simulados sem alterar seus
            cálculos determinísticos.
          </p>
        </div>
        <Button
          type="button"
          size="sm"
          disabled={!blockState.canGenerate || generating || currentPlan !== null}
          onClick={() => void handleGeneratePlan()}
        >
          <Sparkles className="size-4" aria-hidden="true" />
          {generating
            ? "Gerando roteiro..."
            : currentPlan !== null
              ? "Roteiro gerado"
              : "Gerar roteiro tático"}
        </Button>
      </div>

      <AiAnalysisQuotaBar
        quota={quota}
        blockState={blockState}
        startingCheckout={startingCheckout}
        onUpgradeToPro={onUpgradeToPro}
      />

      {errorMessage && (
        <div
          role="alert"
          className="rounded-lg border border-destructive/40 bg-destructive/10 px-4 py-3 text-sm text-destructive"
        >
          {errorMessage}
        </div>
      )}

      {currentPlan && (
        <div className="space-y-4 rounded-lg border border-primary/20 bg-primary/5 p-4">
          <div className="flex flex-wrap items-start justify-between gap-2">
            <div className="space-y-1">
              <h3 className="text-base font-semibold tracking-tight">{currentPlan.headline}</h3>
              <p className="text-sm text-muted-foreground">{currentPlan.summary}</p>
            </div>
            <span className="rounded-full border border-border bg-background px-2.5 py-0.5 text-xs font-medium text-muted-foreground">
              {currentPlan.modelName}
            </span>
          </div>

          <div className="flex flex-wrap gap-2 text-xs text-muted-foreground">
            <span className="rounded-full bg-background px-2.5 py-1 border border-border">
              Críticos: <strong className="text-foreground">{currentPlan.metricsSnapshot.criticalTopicsCount}</strong>
            </span>
            <span className="rounded-full bg-background px-2.5 py-1 border border-border">
              Revisões pendentes:{" "}
              <strong className="text-foreground">{currentPlan.metricsSnapshot.dueReviewsCount}</strong>
            </span>
            {currentPlan.metricsSnapshot.daysUntilExam !== null && (
              <span className="rounded-full bg-background px-2.5 py-1 border border-border">
                Prova em{" "}
                <strong className="text-foreground">
                  {currentPlan.metricsSnapshot.daysUntilExam} dia(s)
                </strong>
              </span>
            )}
            {currentPlan.metricsSnapshot.latestMockExamNetPercentage !== null && (
              <span className="rounded-full bg-background px-2.5 py-1 border border-border">
                Último simulado:{" "}
                <strong className="text-foreground">
                  {currentPlan.metricsSnapshot.latestMockExamNetPercentage
                    .toFixed(1)
                    .replace(".", ",")}
                  %
                </strong>
              </span>
            )}
          </div>

          {currentPlan.priorities.length > 0 && (
            <div className="space-y-2">
              <h4 className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">
                Prioridades da semana
              </h4>
              <ul className="space-y-2">
                {currentPlan.priorities.map((priority, index) => (
                  <li
                    key={`${priority.subjectName}-${index}`}
                    className="rounded-lg border border-border bg-background p-3 space-y-1"
                  >
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <span className="text-sm font-semibold">{priority.subjectName}</span>
                      <span className="rounded-full bg-primary/10 px-2.5 py-0.5 text-xs font-semibold text-primary">
                        {priority.suggestedHoursPercentage}% do tempo
                      </span>
                    </div>
                    <p className="text-sm text-foreground">{priority.action}</p>
                    <p className="text-xs text-muted-foreground">{priority.reason}</p>
                  </li>
                ))}
              </ul>
            </div>
          )}

          {currentPlan.weeklyActions.length > 0 && (
            <div className="space-y-1.5">
              <h4 className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">
                Ações práticas
              </h4>
              <ul className="list-disc space-y-1 pl-5 text-sm text-foreground">
                {currentPlan.weeklyActions.map((action, index) => (
                  <li key={`${action}-${index}`}>{action}</li>
                ))}
              </ul>
            </div>
          )}

          <div className="rounded-lg border border-border bg-background p-3 text-sm">
            <span className="font-semibold text-foreground">Ritmo e fadiga: </span>
            <span className="text-muted-foreground">{currentPlan.fatigueGuidance}</span>
          </div>
        </div>
      )}
    </section>
  );
}
