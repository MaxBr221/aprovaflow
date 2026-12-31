import { useCallback, useEffect, useRef, useState } from "react";
import { Calendar, ClipboardCheck, Pencil, Plus, Trash2 } from "lucide-react";
import { Link } from "react-router-dom";
import {
  CartesianGrid,
  Legend,
  Line,
  LineChart,
  ReferenceLine,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";
import { Button } from "@/components/ui/button";
import { SHARED_CHART_TOOLTIP_STYLE } from "@/dashboard/analyticsChartStyle";
import { extractApiErrorMessage } from "@/lib/api";
import { listStudyPlans } from "@/plans/studyPlansApi";
import type { StudyPlan } from "@/plans/types";
import { MockExamFormModal } from "./MockExamFormModal";
import { deleteMockExam, getMockExamsOverview } from "./mockExamsApi";
import {
  buildExamCountdownState,
  formatIsoDatePtBr,
  formatPenaltyPtBr,
  formatScoreTwoDecimalsPtBr,
} from "./mockExamScoring";
import {
  MOCK_EXAM_SCORING_LABELS,
  type MockExam,
  type MockExamOverview,
} from "./types";

interface ChartPoint {
  pointKey: string;
  dateLabel: string;
  fullDateLabel: string;
  title: string;
  rawScore: number;
  netScore: number;
}

const TARGET_SCORE_STORAGE_PREFIX = "aprovaflow.mockExamTargetScore.";

function loadSavedTargetScore(planId: string): string {
  if (!planId || typeof window === "undefined") {
    return "";
  }
  try {
    return window.localStorage.getItem(`${TARGET_SCORE_STORAGE_PREFIX}${planId}`) ?? "";
  } catch {
    return "";
  }
}

function persistTargetScore(planId: string, rawValue: string): void {
  if (!planId || typeof window === "undefined") {
    return;
  }
  try {
    const trimmed = rawValue.trim();
    if (!trimmed) {
      window.localStorage.removeItem(`${TARGET_SCORE_STORAGE_PREFIX}${planId}`);
      return;
    }
    window.localStorage.setItem(`${TARGET_SCORE_STORAGE_PREFIX}${planId}`, trimmed);
  } catch {
    // Ignore storage restriction errors.
  }
}

export function MockExamsPanel() {
  const [plans, setPlans] = useState<StudyPlan[]>([]);
  const [selectedPlanId, setSelectedPlanId] = useState<string>("");
  const [overview, setOverview] = useState<MockExamOverview | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [modalOpen, setModalOpen] = useState(false);
  const [editingExam, setEditingExam] = useState<MockExam | null>(null);
  const [pendingDeleteId, setPendingDeleteId] = useState<string | null>(null);
  const [deletingId, setDeletingId] = useState<string | null>(null);
  const [targetScoreInput, setTargetScoreInput] = useState("");

  const activeControllerRef = useRef<AbortController | null>(null);

  const loadData = useCallback(async (planIdOverride?: string) => {
    activeControllerRef.current?.abort();
    const controller = new AbortController();
    activeControllerRef.current = controller;

    setLoading(true);
    setError(null);
    try {
      const [loadedPlans, loadedOverview] = await Promise.all([
        listStudyPlans(controller.signal),
        getMockExamsOverview(planIdOverride, controller.signal),
      ]);
      if (controller.signal.aborted) {
        return;
      }
      setPlans(loadedPlans);
      setOverview(loadedOverview);
      if (planIdOverride) {
        setSelectedPlanId(planIdOverride);
      } else if (loadedOverview.planId) {
        setSelectedPlanId(loadedOverview.planId);
      }
    } catch (err) {
      if (!controller.signal.aborted) {
        setError(
          extractApiErrorMessage(err, "Não foi possível carregar os simulados."),
        );
      }
    } finally {
      if (!controller.signal.aborted) {
        setLoading(false);
      }
    }
  }, []);

  useEffect(() => {
    void loadData(undefined);
    return () => {
      activeControllerRef.current?.abort();
    };
  }, [loadData]);

  async function handlePlanFilterChange(nextPlanId: string) {
    setSelectedPlanId(nextPlanId);
    setPendingDeleteId(null);
    await loadData(nextPlanId);
  }

  function handleSavedExam(saved: MockExam) {
    setModalOpen(false);
    setEditingExam(null);
    setSelectedPlanId(saved.planId);
    void loadData(saved.planId);
  }

  async function handleConfirmDelete(mockExamId: string) {
    setDeletingId(mockExamId);
    setError(null);
    try {
      await deleteMockExam(mockExamId);
      setPendingDeleteId(null);
      await loadData(selectedPlanId || overview?.planId || undefined);
    } catch (err) {
      setError(extractApiErrorMessage(err, "Não foi possível excluir o simulado."));
    } finally {
      setDeletingId(null);
    }
  }

  const chartData: ChartPoint[] =
    overview?.items.map((item) => ({
      pointKey: item.id,
      dateLabel: formatIsoDatePtBr(item.takenOn, false),
      fullDateLabel: formatIsoDatePtBr(item.takenOn, true),
      title: item.title,
      rawScore: item.rawScore,
      netScore: item.netScore,
    })) ?? [];

  const dateLabelByPointKey = new Map(
    chartData.map((point) => [point.pointKey, point.dateLabel]),
  );

  const countdown = overview ? buildExamCountdownState(overview) : null;
  const effectivePlanId = selectedPlanId || overview?.planId || "";

  useEffect(() => {
    setTargetScoreInput(loadSavedTargetScore(effectivePlanId));
  }, [effectivePlanId]);

  const parsedTargetScore =
    targetScoreInput.trim() === ""
      ? null
      : Number(targetScoreInput.trim().replace(",", "."));
  const validTargetScore =
    parsedTargetScore !== null &&
    Number.isFinite(parsedTargetScore) &&
    parsedTargetScore >= 0
      ? parsedTargetScore
      : null;

  const targetDelta =
    validTargetScore !== null && overview?.latestNetScore !== null && overview?.latestNetScore !== undefined
      ? overview.latestNetScore - validTargetScore
      : null;

  function handleTargetScoreChange(nextValue: string) {
    setTargetScoreInput(nextValue);
    persistTargetScore(effectivePlanId || "default", nextValue);
  }

  return (
    <section
      aria-label="Evolução de Simulados"
      className="space-y-5 rounded-xl border border-border p-6"
    >
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="space-y-1">
          <div className="flex items-center gap-2">
            <ClipboardCheck className="size-5 text-primary" aria-hidden="true" />
            <h2 className="text-lg font-semibold tracking-tight">
              Evolução de Simulados
            </h2>
          </div>
          <p className="text-xs text-muted-foreground">
            Registro completo de notas bruta e líquida com acompanhamento até a data da prova do edital.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          {plans.length > 0 && (
            <select
              id="mock-exam-filter-plan"
              aria-label="Edital dos simulados"
              value={selectedPlanId || overview?.planId || ""}
              onChange={(e) => void handlePlanFilterChange(e.target.value)}
              className="flex h-9 rounded-md border border-input bg-background px-3 py-1 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
            >
              {plans.map((plan) => (
                <option key={plan.id} value={plan.id}>
                  {plan.name}
                  {plan.active ? " (Ativo)" : ""}
                </option>
              ))}
            </select>
          )}
          <Button
            type="button"
            size="sm"
            disabled={plans.length === 0}
            onClick={() => {
              setEditingExam(null);
              setModalOpen(true);
            }}
          >
            <Plus className="size-4" aria-hidden="true" />
            Registrar simulado
          </Button>
        </div>
      </div>

      {error && (
        <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-destructive/40 bg-destructive/10 px-3 py-2 text-xs text-destructive">
          <span>{error}</span>
          <Button
            type="button"
            size="sm"
            variant="outline"
            onClick={() => void loadData(selectedPlanId || undefined)}
          >
            Tentar novamente
          </Button>
        </div>
      )}

      {loading && !overview ? (
        <p role="status" className="text-sm text-muted-foreground">
          Carregando simulados...
        </p>
      ) : (
        overview && (
          <div className="space-y-4">
            {countdown && (
              <div
                aria-label="Contagem regressiva até a prova"
                className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-border bg-muted/30 px-4 py-2.5 text-xs"
              >
                <div className="flex items-center gap-2 font-medium text-foreground">
                  <Calendar className="size-4 text-primary" aria-hidden="true" />
                  <span>{countdown.text}</span>
                </div>
                {(countdown.needsDateSetup || countdown.needsPlanSetup) && (
                  <Link
                    to="/editais"
                    className="font-medium text-primary hover:underline"
                  >
                    {countdown.needsDateSetup ? "Definir data" : "Ir para Meus Editais"}
                  </Link>
                )}
              </div>
            )}

            <div className="grid gap-3 sm:grid-cols-4">
              <div className="rounded-lg border border-border p-3">
                <p className="text-xs text-muted-foreground">Simulados</p>
                <p className="mt-1 text-lg font-bold tracking-tight">
                  {overview.totalMockExams}
                </p>
              </div>
              <div className="rounded-lg border border-border p-3">
                <p className="text-xs text-muted-foreground">Última nota líquida</p>
                <p className="mt-1 text-lg font-bold tracking-tight">
                  {formatScoreTwoDecimalsPtBr(overview.latestNetScore)}
                </p>
                {overview.scoreDeltaSinceFirst !== null && (
                  <p className="mt-0.5 text-[11px] text-muted-foreground">
                    Evolução desde o 1º:{" "}
                    {overview.scoreDeltaSinceFirst > 0 ? "+" : ""}
                    {formatScoreTwoDecimalsPtBr(overview.scoreDeltaSinceFirst)}
                  </p>
                )}
              </div>
              <div className="rounded-lg border border-border p-3">
                <p className="text-xs text-muted-foreground">Melhor nota líquida</p>
                <p className="mt-1 text-lg font-bold tracking-tight">
                  {formatScoreTwoDecimalsPtBr(overview.bestNetScore)}
                </p>
              </div>
              <div className="rounded-lg border border-border p-3">
                <p className="text-xs text-muted-foreground">Aproveitamento médio</p>
                <p className="mt-1 text-lg font-bold tracking-tight">
                  {overview.averageNetPercentage === null
                    ? "—"
                    : `${formatScoreTwoDecimalsPtBr(overview.averageNetPercentage)}%`}
                </p>
              </div>
            </div>

            <div className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-border/80 bg-muted/20 px-4 py-2.5 text-xs">
              <div className="flex flex-wrap items-center gap-2">
                <label
                  htmlFor="mock-exam-target-score"
                  className="font-medium text-foreground"
                >
                  Nota de corte alvo
                </label>
                <input
                  id="mock-exam-target-score"
                  aria-label="Nota de corte"
                  type="number"
                  step="0.5"
                  min={0}
                  placeholder="Ex: 70"
                  value={targetScoreInput}
                  onChange={(e) => handleTargetScoreChange(e.target.value)}
                  className="h-8 w-24 rounded-md border border-input bg-background px-2.5 text-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
                />
              </div>

              {targetDelta !== null && (
                <span
                  className={
                    targetDelta >= 0
                      ? "rounded-full border border-emerald-500/30 bg-emerald-500/10 px-2.5 py-0.5 font-medium text-emerald-700 dark:text-emerald-300"
                      : "rounded-full border border-amber-500/30 bg-amber-500/10 px-2.5 py-0.5 font-medium text-amber-800 dark:text-amber-300"
                  }
                >
                  {targetDelta >= 0
                    ? `Acima da nota de corte (+${formatScoreTwoDecimalsPtBr(targetDelta)})`
                    : `Faltam ${formatScoreTwoDecimalsPtBr(Math.abs(targetDelta))} pts para o corte`}
                </span>
              )}
            </div>

            {(() => {
              const latestExam = overview.items.at(-1);
              if (
                !latestExam ||
                latestExam.wrongAnswers <= 0 ||
                latestExam.wrongPenalty <= 0
              ) {
                return null;
              }
              const lostPoints = latestExam.wrongAnswers * latestExam.wrongPenalty;
              return (
                <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-amber-500/40 bg-amber-500/10 px-4 py-2.5 text-xs text-amber-900 dark:text-amber-200">
                  <p>
                    Detector de Chute: os {latestExam.wrongAnswers} erros descontaram -
                    {formatScoreTwoDecimalsPtBr(lostPoints)} pts no último simulado (bruta{" "}
                    {formatScoreTwoDecimalsPtBr(latestExam.rawScore)} → líquida{" "}
                    {formatScoreTwoDecimalsPtBr(latestExam.netScore)}).
                  </p>
                  <span className="font-medium">
                    Deixar em branco preserva pontos quando há dúvida alta.
                  </span>
                </div>
              );
            })()}

            {overview.items.length === 0 ? (
              <div className="rounded-lg border border-dashed border-border p-6 text-center text-sm text-muted-foreground">
                Nenhum simulado registrado para este edital ainda. Clique em &ldquo;Registrar simulado&rdquo; para acompanhar sua evolução.
              </div>
            ) : (
              <>
                <section
                  aria-label="Gráfico de evolução dos simulados"
                  className="rounded-lg border border-border p-4"
                >
                  <ResponsiveContainer
                    width="100%"
                    height={240}
                    initialDimension={{ width: 640, height: 240 }}
                  >
                    <LineChart
                      data={chartData}
                      margin={{ top: 8, right: 16, left: 0, bottom: 4 }}
                    >
                      <CartesianGrid strokeDasharray="3 3" stroke="currentColor" strokeOpacity={0.16} vertical={false} />
                      <XAxis
                        dataKey="pointKey"
                        tick={{ fontSize: 12, fill: "currentColor" }}
                        tickFormatter={(key: string) =>
                          dateLabelByPointKey.get(key) ?? key
                        }
                      />
                      <YAxis tick={{ fontSize: 12, fill: "currentColor" }} width={44} />
                      <Tooltip
                        contentStyle={SHARED_CHART_TOOLTIP_STYLE}
                        labelFormatter={(_label, payload) => {
                          const row = payload?.[0]?.payload as ChartPoint | undefined;
                          return row
                            ? `${row.title} (${row.fullDateLabel})`
                            : String(_label);
                        }}
                      />
                      <Legend />
                      {validTargetScore !== null && (
                        <ReferenceLine
                          y={validTargetScore}
                          stroke="#F59E0B"
                          strokeDasharray="4 4"
                          label={{
                            value: `Corte ${formatScoreTwoDecimalsPtBr(validTargetScore)}`,
                            position: "insideTopRight",
                            fill: "#F59E0B",
                            fontSize: 11,
                          }}
                        />
                      )}
                      <Line
                        type="monotone"
                        dataKey="rawScore"
                        name="Nota bruta"
                        stroke="#64748B"
                        strokeWidth={2}
                        dot={{ r: 3 }}
                      />
                      <Line
                        type="monotone"
                        dataKey="netScore"
                        name="Nota líquida"
                        stroke="#2563EB"
                        strokeWidth={2.5}
                        dot={{ r: 4 }}
                      />
                    </LineChart>
                  </ResponsiveContainer>
                </section>

                <ul className="divide-y divide-border rounded-lg border border-border">
                  {[...overview.items].reverse().map((exam) => {
                    const awaitingConfirm = pendingDeleteId === exam.id;
                    const isDeletingThis = deletingId === exam.id;

                    return (
                      <li
                        key={exam.id}
                        className="flex flex-col gap-3 p-4 sm:flex-row sm:items-center sm:justify-between"
                      >
                        <div className="min-w-0 space-y-1">
                          <div className="flex flex-wrap items-center gap-2">
                            <span className="font-medium text-foreground">
                              {exam.title}
                            </span>
                            <span className="rounded border border-border px-1.5 py-0.5 text-[11px] text-muted-foreground">
                              {MOCK_EXAM_SCORING_LABELS[exam.scoringMode]}
                              {exam.scoringMode === "CUSTOM"
                                ? ` (-${formatPenaltyPtBr(exam.wrongPenalty)})`
                                : ""}
                            </span>
                            <span className="text-xs text-muted-foreground">
                              {formatIsoDatePtBr(exam.takenOn, true)}
                            </span>
                          </div>
                          <div className="flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-muted-foreground">
                            <span>
                              Bruta:{" "}
                              <strong className="text-foreground">
                                {formatScoreTwoDecimalsPtBr(exam.rawScore)}
                              </strong>
                            </span>
                            <span>
                              Líquida:{" "}
                              <strong className="text-foreground">
                                {formatScoreTwoDecimalsPtBr(exam.netScore)}
                              </strong>{" "}
                              ({formatScoreTwoDecimalsPtBr(exam.netPercentage)}%)
                            </span>
                            <span>
                              {exam.correctAnswers}C / {exam.wrongAnswers}E /{" "}
                              {exam.blankAnswers}B de {exam.totalQuestions}
                            </span>
                            {exam.durationMinutes && <span>{exam.durationMinutes} min</span>}
                          </div>
                          {exam.notes && (
                            <p className="text-xs text-muted-foreground">{exam.notes}</p>
                          )}
                        </div>

                        <div className="flex shrink-0 flex-wrap items-center gap-2">
                          {awaitingConfirm ? (
                            <>
                              <Button
                                type="button"
                                size="sm"
                                variant="destructive"
                                disabled={isDeletingThis}
                                onClick={() => void handleConfirmDelete(exam.id)}
                              >
                                {isDeletingThis ? "Excluindo..." : "Confirmar exclusão"}
                              </Button>
                              <Button
                                type="button"
                                size="sm"
                                variant="ghost"
                                disabled={isDeletingThis}
                                onClick={() => setPendingDeleteId(null)}
                              >
                                Cancelar
                              </Button>
                            </>
                          ) : (
                            <>
                              <Button
                                type="button"
                                size="sm"
                                variant="outline"
                                onClick={() => {
                                  setEditingExam(exam);
                                  setModalOpen(true);
                                }}
                              >
                                <Pencil className="size-3.5" aria-hidden="true" />
                                Editar
                              </Button>
                              <Button
                                type="button"
                                size="sm"
                                variant="ghost"
                                onClick={() => setPendingDeleteId(exam.id)}
                              >
                                <Trash2 className="size-3.5" aria-hidden="true" />
                                Excluir
                              </Button>
                            </>
                          )}
                        </div>
                      </li>
                    );
                  })}
                </ul>
              </>
            )}
          </div>
        )
      )}

      {modalOpen && (
        <MockExamFormModal
          key={editingExam?.id ?? "new"}
          plans={plans}
          defaultPlanId={selectedPlanId || overview?.planId || plans[0]?.id || ""}
          editingExam={editingExam}
          onClose={() => {
            setModalOpen(false);
            setEditingExam(null);
          }}
          onSaved={handleSavedExam}
        />
      )}
    </section>
  );
}
