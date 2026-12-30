import { useEffect, useMemo, useState } from "react";
import { BarChart3, CheckCircle2, Clock, Gauge, Play, Thermometer, TrendingUp } from "lucide-react";
import { Link } from "react-router-dom";
import {
  Bar,
  BarChart,
  CartesianGrid,
  Line,
  LineChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";
import { getMyEntitlements } from "@/auth/entitlementsApi";
import { useAuth } from "@/auth/AuthContext";
import { useProCheckout } from "@/auth/useProCheckout";
import type { PlanEntitlements } from "@/auth/types";
import { getAnalytics } from "@/dashboard/analyticsApi";
import type { AnalyticsRangeQuery, AnalyticsResponse } from "@/dashboard/types";
import { Button } from "@/components/ui/button";
import { PageLoadingSkeleton } from "@/components/ui/PageLoadingSkeleton";
import { extractApiErrorMessage } from "@/lib/api";
import { cn } from "@/lib/utils";
import {
  EMPTY_FATIGUE_THERMOMETER,
  FATIGUE_LEVEL_METADATA,
  formatAccuracyOrDash,
  formatDropPoints,
  formatOneDecimalPtBr as formatOneDecimal,
} from "@/study/fatigue";

const RANGE_OPTIONS: ReadonlyArray<{
  value: AnalyticsRangeQuery;
  label: string;
  daysLabel: string;
  proOnly: boolean;
}> = [
  { value: "week", label: "Semana", daysLabel: "últimos 7 dias", proOnly: false },
  { value: "month", label: "Mês", daysLabel: "últimos 30 dias", proOnly: true },
  { value: "quarter", label: "Trimestre", daysLabel: "últimos 90 dias", proOnly: true },
  { value: "year", label: "Ano", daysLabel: "últimos 365 dias", proOnly: true },
];

type EvolutionGranularity = "daily" | "weekly" | "monthly";

const GRANULARITY_OPTIONS: ReadonlyArray<{
  value: EvolutionGranularity;
  buttonLabel: string;
  chartAriaLabel: string;
  chartTitle: string;
  accuracyTitle: string;
  summaryNoun: string;
}> = [
  {
    value: "daily",
    buttonLabel: "Diário",
    chartAriaLabel: "Horas líquidas por dia",
    chartTitle: "Horas líquidas por dia",
    accuracyTitle: "Evolução diária da taxa de acerto",
    summaryNoun: "dias ativos",
  },
  {
    value: "weekly",
    buttonLabel: "Semanal",
    chartAriaLabel: "Horas líquidas por semana",
    chartTitle: "Horas líquidas por semana",
    accuracyTitle: "Evolução semanal da taxa de acerto (12 semanas)",
    summaryNoun: "semanas ativas",
  },
  {
    value: "monthly",
    buttonLabel: "Mensal",
    chartAriaLabel: "Horas líquidas por mês",
    chartTitle: "Horas líquidas por mês",
    accuracyTitle: "Evolução mensal da taxa de acerto (12 meses)",
    summaryNoun: "meses ativos",
  },
];

interface NormalizedEvolutionRow {
  label: string;
  tooltipLabel: string;
  totalMinutes: number;
  hours: number;
  accuracyRate: number | null;
}

function formatShortDate(isoDate: string): string {
  const parts = isoDate.split("-");
  if (parts.length !== 3) {
    return isoDate;
  }
  return `${parts[2]}/${parts[1]}`;
}

function accuracyBarClass(accuracyRate: number): string {
  if (accuracyRate < 60) {
    return "bg-red-500";
  }
  if (accuracyRate < 80) {
    return "bg-amber-500";
  }
  return "bg-emerald-500";
}

function accuracyTextClass(accuracyRate: number): string {
  if (accuracyRate < 60) {
    return "text-red-700";
  }
  if (accuracyRate < 80) {
    return "text-amber-800";
  }
  return "text-emerald-700";
}

export function AnalyticsPage() {
  const { user } = useAuth();
  const [range, setRange] = useState<AnalyticsRangeQuery>("week");
  const [granularity, setGranularity] = useState<EvolutionGranularity>("daily");
  const [entitlements, setEntitlements] = useState<PlanEntitlements | null>(null);
  const [data, setData] = useState<AnalyticsResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const { startingCheckout, startCheckout } = useProCheckout(setErrorMessage);

  useEffect(() => {
    const controller = new AbortController();
    void getMyEntitlements(controller.signal)
      .then((res) => {
        if (!controller.signal.aborted) {
          setEntitlements(res);
        }
      })
      .catch(() => {
        // Usa user.planType do AuthContext caso /me/entitlements não esteja disponível.
      });
    return () => controller.abort();
  }, []);

  const isPro = (entitlements?.planType ?? user?.planType) === "PRO";
  const allowedRanges = useMemo<ReadonlySet<AnalyticsRangeQuery>>(() => {
    if (entitlements?.allowedAnalyticsRanges) {
      return new Set(entitlements.allowedAnalyticsRanges);
    }
    return new Set(isPro ? ["week", "month", "quarter", "year"] : ["week"]);
  }, [entitlements, isPro]);

  useEffect(() => {
    const controller = new AbortController();

    async function load() {
      try {
        setLoading(true);
        setErrorMessage(null);
        const response = await getAnalytics(range, controller.signal);
        if (!controller.signal.aborted) {
          setData(response);
        }
      } catch (err) {
        if (!controller.signal.aborted) {
          setErrorMessage(
            extractApiErrorMessage(err, "Não foi possível carregar os relatórios de desempenho."),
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
  }, [range]);

  const granularityMeta = useMemo(
    () => GRANULARITY_OPTIONS.find((item) => item.value === granularity) ?? GRANULARITY_OPTIONS[0],
    [granularity],
  );

  const seriesData = useMemo<NormalizedEvolutionRow[]>(() => {
    if (!data) {
      return [];
    }
    if (granularity === "weekly") {
      return (data.weeklyEvolution ?? []).map((entry) => ({
        label: entry.label,
        tooltipLabel: `Semana de ${entry.label}`,
        totalMinutes: entry.totalMinutes,
        hours: entry.hours,
        accuracyRate: entry.accuracyRate,
      }));
    }
    if (granularity === "monthly") {
      return (data.monthlyEvolution ?? []).map((entry) => ({
        label: entry.label,
        tooltipLabel: `Mês ${entry.label}`,
        totalMinutes: entry.totalMinutes,
        hours: entry.hours,
        accuracyRate: entry.accuracyRate,
      }));
    }
    return (data.dailyHours ?? []).map((entry) => {
      const shortDate = formatShortDate(entry.date);
      return {
        label: shortDate,
        tooltipLabel: `Dia ${shortDate}`,
        totalMinutes: entry.totalMinutes,
        hours: entry.hours,
        accuracyRate: entry.accuracyRate ?? null,
      };
    });
  }, [data, granularity]);

  const seriesTotalHours = useMemo(
    () =>
      seriesData.reduce((acc, point) => acc + point.totalMinutes, 0) / 60,
    [seriesData],
  );
  const activePeriodsCount = useMemo(
    () => seriesData.filter((point) => point.totalMinutes > 0).length,
    [seriesData],
  );
  const accuracyPoints = useMemo(
    () => seriesData.filter((point) => point.accuracyRate !== null),
    [seriesData],
  );
  const latestAccuracyPoint = accuracyPoints.at(-1) ?? null;

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div className="space-y-1">
          <h1 className="text-2xl font-bold tracking-tight">Desempenho</h1>
          <p className="text-sm text-muted-foreground">
            Horas líquidas por dia, ranking de acerto por matéria e ritmo médio em questões por hora.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2" role="group" aria-label="Filtro de período">
          {RANGE_OPTIONS.map((option) => {
            const active = range === option.value;
            const allowed = allowedRanges.has(option.value);
            return (
              <Button
                key={option.value}
                type="button"
                size="sm"
                variant={active ? "default" : "outline"}
                aria-pressed={active}
                disabled={!allowed}
                onClick={() => setRange(option.value)}
              >
                <span>{option.label}</span>
                {option.proOnly && !allowed && (
                  <span className="rounded bg-amber-500/15 px-1 text-[10px] font-semibold text-amber-800">
                    Pro
                  </span>
                )}
              </Button>
            );
          })}
        </div>
      </div>

      {!isPro && (
        <div
          role="region"
          aria-label="Limite de histórico do plano Free"
          className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-amber-500/40 bg-amber-500/10 px-4 py-2.5 text-xs text-foreground"
        >
          <span>
            Histórico estendido (Mês, Trimestre e Ano) disponível no plano Pro. No plano Free você acompanha os últimos 7 dias e a evolução semanal/mensal agregada.
          </span>
          <Button
            type="button"
            size="sm"
            variant="default"
            disabled={startingCheckout}
            onClick={() => void startCheckout()}
          >
            {startingCheckout ? "Abrindo checkout..." : "Assinar Pro"}
          </Button>
        </div>
      )}

      {errorMessage && (
        <div
          role="alert"
          className="rounded-lg border border-destructive/40 bg-destructive/10 px-4 py-3 text-sm text-destructive"
        >
          {errorMessage}
        </div>
      )}

      {loading && !data ? (
        <PageLoadingSkeleton label="Carregando métricas de desempenho..." />
      ) : (
        data && (
          <div className="space-y-6">
            <div className="grid gap-4 sm:grid-cols-3">
              <section
                aria-label="Total de horas líquidas"
                className="rounded-xl border border-border p-5"
              >
                <div className="flex items-center justify-between text-xs font-medium text-muted-foreground">
                  <span>Horas líquidas</span>
                  <Clock className="size-4 text-primary" aria-hidden="true" />
                </div>
                <p className="mt-2 text-2xl font-bold tracking-tight">
                  {formatOneDecimal(data.totalHours)} h
                </p>
                <p className="mt-1 text-xs text-muted-foreground">
                  {Math.round(data.totalDurationSeconds / 60)} min no período (
                  {formatShortDate(data.startDate)} – {formatShortDate(data.endDate)})
                </p>
              </section>

              <section
                aria-label="Questões e acertos"
                className="rounded-xl border border-border p-5"
              >
                <div className="flex items-center justify-between text-xs font-medium text-muted-foreground">
                  <span>Questões resolvidas</span>
                  <CheckCircle2 className="size-4 text-emerald-600" aria-hidden="true" />
                </div>
                <p className="mt-2 text-2xl font-bold tracking-tight">
                  {data.totalQuestionsAttempted}
                </p>
                <p className="mt-1 text-xs text-muted-foreground">
                  {data.totalQuestionsCorrect} de {data.totalQuestionsAttempted} acertos
                </p>
              </section>

              <section
                aria-label="Ritmo médio"
                className="rounded-xl border border-border p-5"
              >
                <div className="flex items-center justify-between text-xs font-medium text-muted-foreground">
                  <span>Ritmo médio</span>
                  <Gauge className="size-4 text-amber-500" aria-hidden="true" />
                </div>
                <p className="mt-2 text-2xl font-bold tracking-tight">
                  {formatOneDecimal(data.averageQuestionsPerHour)} q/h
                </p>
                <p className="mt-1 text-xs text-muted-foreground">
                  questões por hora líquida
                </p>
              </section>
            </div>

            <div className="grid gap-6 lg:grid-cols-12">
              <section
                aria-label={granularityMeta.chartAriaLabel}
                className="space-y-4 rounded-xl border border-border p-6 lg:col-span-7"
              >
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div>
                    <h2 className="text-lg font-semibold tracking-tight">
                      {granularityMeta.chartTitle}
                    </h2>
                    <p className="text-xs text-muted-foreground">
                      {granularity === "daily" ? (
                        <>
                          Distribuição diária no período selecionado (
                          {RANGE_OPTIONS.find((item) => item.value === range)?.daysLabel ?? "últimos 7 dias"}
                          ).
                        </>
                      ) : granularity === "weekly" ? (
                        "Evolução agregada das últimas 12 semanas (liberada em todos os planos)."
                      ) : (
                        "Evolução agregada dos últimos 12 meses (liberada em todos os planos)."
                      )}
                    </p>
                  </div>

                  <div className="flex items-center gap-2">
                    <div
                      role="group"
                      aria-label="Agrupamento da evolução"
                      className="inline-flex rounded-lg border border-border bg-muted/40 p-0.5"
                    >
                      {GRANULARITY_OPTIONS.map((option) => {
                        const selected = granularity === option.value;
                        return (
                          <button
                            key={option.value}
                            type="button"
                            aria-pressed={selected}
                            onClick={() => setGranularity(option.value)}
                            className={cn(
                              "rounded-md px-2.5 py-1 text-xs font-medium transition-colors",
                              selected
                                ? "bg-background text-foreground shadow-xs"
                                : "text-muted-foreground hover:text-foreground",
                            )}
                          >
                            {option.buttonLabel}
                          </button>
                        );
                      })}
                    </div>
                    <BarChart3 className="size-5 text-muted-foreground" aria-hidden="true" />
                  </div>
                </div>

                {granularity !== "daily" && activePeriodsCount > 0 && (
                  <p className="text-xs text-muted-foreground">
                    Total no agrupamento:{" "}
                    <strong className="text-foreground">
                      {formatOneDecimal(seriesTotalHours)} h
                    </strong>{" "}
                    · {activePeriodsCount} {granularityMeta.summaryNoun}
                  </p>
                )}

                {activePeriodsCount === 0 ? (
                  <div className="flex flex-col items-center justify-center space-y-3 rounded-lg border border-dashed border-border p-8 text-center">
                    <p className="text-sm font-medium text-foreground">
                      {granularity === "daily"
                        ? "Nenhuma sessão de estudo registrada neste período."
                        : "Nenhuma sessão de estudo registrada neste agrupamento."}
                    </p>
                    <p className="text-xs text-muted-foreground">
                      Conclua uma sessão no cronômetro para acompanhar sua evolução aqui.
                    </p>
                    <Button asChild size="sm">
                      <Link to="/foco">
                        <Play className="size-4" aria-hidden="true" />
                        Iniciar sessão de estudo
                      </Link>
                    </Button>
                  </div>
                ) : (
                  <div className="h-72 w-full">
                    <ResponsiveContainer
                      width="100%"
                      height={280}
                      initialDimension={{ width: 640, height: 280 }}
                    >
                      <BarChart
                        data={seriesData}
                        margin={{ top: 8, right: 12, left: 0, bottom: 4 }}
                      >
                        <CartesianGrid strokeDasharray="3 3" vertical={false} />
                        <XAxis
                          dataKey="label"
                          tick={{ fontSize: 12 }}
                          interval={
                            granularity === "daily"
                              ? range === "week"
                                ? 0
                                : range === "month"
                                  ? 4
                                  : range === "quarter"
                                    ? 14
                                    : 45
                              : 0
                          }
                        />
                        <YAxis
                          tick={{ fontSize: 12 }}
                          width={42}
                          tickFormatter={(value: number) => `${value}h`}
                        />
                        <Tooltip
                          formatter={(value) => [
                            `${formatOneDecimal(Number(value ?? 0))} h`,
                            "Horas líquidas",
                          ]}
                          labelFormatter={(_label, payload) => {
                            const row = payload?.[0]?.payload as NormalizedEvolutionRow | undefined;
                            return row?.tooltipLabel ?? String(_label);
                          }}
                        />
                        <Bar
                          dataKey="hours"
                          name="Horas líquidas"
                          fill="#2563EB"
                          radius={[4, 4, 0, 0]}
                        />
                      </BarChart>
                    </ResponsiveContainer>
                  </div>
                )}
              </section>

              <section
                aria-label="Ranking de acerto por matéria"
                className="space-y-4 rounded-xl border border-border p-6 lg:col-span-5"
              >
                <div>
                  <h2 className="text-lg font-semibold tracking-tight">
                    Ranking de acerto por matéria
                  </h2>
                  <p className="text-xs text-muted-foreground">
                    Ordenado da matéria mais fraca para a mais forte.
                  </p>
                </div>

                {data.subjectAccuracy.length === 0 ? (
                  <div className="flex flex-col items-center justify-center space-y-3 rounded-lg border border-dashed border-border p-8 text-center">
                    <p className="text-sm font-medium text-foreground">
                      Nenhuma questão respondida neste período.
                    </p>
                    <p className="text-xs text-muted-foreground">
                      Ao registrar questões nas sessões de estudo, suas matérias aparecem aqui ranqueadas pela taxa de acerto.
                    </p>
                    <Button asChild size="sm" variant="outline">
                      <Link to="/foco">Registrar no Foco</Link>
                    </Button>
                  </div>
                ) : (
                  <ul className="space-y-3">
                    {data.subjectAccuracy.map((subject) => {
                      const barWidth = Math.min(100, Math.max(0, subject.accuracyRate));
                      return (
                        <li
                          key={subject.subjectId}
                          className="space-y-1.5 rounded-lg border border-border/70 p-3"
                        >
                          <div className="flex items-center justify-between gap-2 text-sm">
                            <div className="flex min-w-0 items-center gap-2">
                              <span
                                className="size-2.5 shrink-0 rounded-full"
                                style={{ backgroundColor: subject.subjectColorHex }}
                                aria-hidden="true"
                              />
                              <span className="truncate font-medium">{subject.subjectName}</span>
                            </div>
                            <span
                              className={cn(
                                "shrink-0 font-semibold",
                                accuracyTextClass(subject.accuracyRate),
                              )}
                            >
                              {formatOneDecimal(subject.accuracyRate)}%
                            </span>
                          </div>

                          <div className="h-2 w-full overflow-hidden rounded-full bg-secondary">
                            <div
                              className={cn("h-full transition-all", accuracyBarClass(subject.accuracyRate))}
                              style={{ width: `${barWidth}%` }}
                            />
                          </div>

                          <p className="text-xs text-muted-foreground">
                            {subject.questionsCorrect}/{subject.questionsAttempted} questões
                          </p>
                        </li>
                      );
                    })}
                  </ul>
                )}
              </section>
            </div>

            <section
              aria-label="Evolução da taxa de acerto"
              className="space-y-4 rounded-xl border border-border p-6"
            >
              <div className="flex flex-wrap items-start justify-between gap-3">
                <div>
                  <div className="flex items-center gap-2">
                    <TrendingUp className="size-5 text-emerald-600" aria-hidden="true" />
                    <h2 className="text-lg font-semibold tracking-tight">
                      {granularityMeta.accuracyTitle}
                    </h2>
                  </div>
                  <p className="text-xs text-muted-foreground">
                    Acompanhe a progressão dos seus acertos ao longo do tempo no agrupamento selecionado.
                  </p>
                </div>

                {latestAccuracyPoint && latestAccuracyPoint.accuracyRate !== null && (
                  <span className="inline-flex items-center rounded-full border border-emerald-500/30 bg-emerald-500/10 px-2.5 py-0.5 text-xs font-medium text-emerald-700">
                    Último registro: {latestAccuracyPoint.label} —{" "}
                    {formatOneDecimal(latestAccuracyPoint.accuracyRate)}%
                  </span>
                )}
              </div>

              {accuracyPoints.length === 0 ? (
                <div className="flex flex-col items-center justify-center space-y-2 rounded-lg border border-dashed border-border p-6 text-center">
                  <p className="text-sm font-medium text-foreground">
                    Nenhuma questão registrada neste agrupamento.
                  </p>
                  <p className="text-xs text-muted-foreground">
                    Ao finalizar sessões com questões, a curva de evolução do acerto aparece aqui.
                  </p>
                </div>
              ) : (
                <div className="h-64 w-full">
                  <ResponsiveContainer
                    width="100%"
                    height={240}
                    initialDimension={{ width: 640, height: 240 }}
                  >
                    <LineChart
                      data={seriesData}
                      margin={{ top: 8, right: 12, left: 0, bottom: 4 }}
                    >
                      <CartesianGrid strokeDasharray="3 3" vertical={false} />
                      <XAxis
                        dataKey="label"
                        tick={{ fontSize: 12 }}
                        interval={
                          granularity === "daily"
                            ? range === "week"
                              ? 0
                              : range === "month"
                                ? 4
                                : range === "quarter"
                                  ? 14
                                  : 45
                            : 0
                        }
                      />
                      <YAxis
                        domain={[0, 100]}
                        tick={{ fontSize: 12 }}
                        width={42}
                        tickFormatter={(value: number) => `${value}%`}
                      />
                      <Tooltip
                        formatter={(value) => [
                          `${formatOneDecimal(Number(value ?? 0))}%`,
                          "Taxa de acerto",
                        ]}
                        labelFormatter={(_label, payload) => {
                          const row = payload?.[0]?.payload as NormalizedEvolutionRow | undefined;
                          return row?.tooltipLabel ?? String(_label);
                        }}
                      />
                      <Line
                        type="monotone"
                        dataKey="accuracyRate"
                        name="Taxa de acerto"
                        stroke="#10B981"
                        strokeWidth={2.5}
                        dot={{ r: 3 }}
                        connectNulls
                      />
                    </LineChart>
                  </ResponsiveContainer>
                </div>
              )}
            </section>

            {(() => {
              const thermometer = data.fatigueThermometer ?? EMPTY_FATIGUE_THERMOMETER;
              const fatigueMeta = FATIGUE_LEVEL_METADATA[thermometer.level];
              return (
                <section
                  aria-label="Termômetro de Fadiga"
                  className={cn("space-y-4 rounded-xl border p-6", fatigueMeta.bannerClass)}
                >
                  <div className="flex flex-wrap items-start justify-between gap-3">
                    <div className="space-y-1">
                      <div className="flex items-center gap-2">
                        <Thermometer className="size-5 text-primary" aria-hidden="true" />
                        <h2 className="text-lg font-semibold tracking-tight">
                          Termômetro de Fadiga
                        </h2>
                      </div>
                      <p className="text-xs text-muted-foreground">
                        Compara seu acerto antes e após {thermometer.thresholdMinutes} minutos contínuos (pausas de até 15 min mantêm o bloco).
                      </p>
                    </div>
                    <span
                      className={cn(
                        "inline-flex items-center rounded-full border px-2.5 py-0.5 text-xs font-medium",
                        fatigueMeta.badgeClass,
                      )}
                    >
                      {fatigueMeta.label}
                    </span>
                  </div>

                  <div className="grid gap-3 sm:grid-cols-4">
                    <div className="rounded-lg border border-border/70 bg-background/80 p-3">
                      <p className="text-xs text-muted-foreground">Maior bloco contínuo</p>
                      <p className="mt-1 text-lg font-bold tracking-tight">
                        {thermometer.maxContinuousMinutes} min
                      </p>
                    </div>
                    <div className="rounded-lg border border-border/70 bg-background/80 p-3">
                      <p className="text-xs text-muted-foreground">
                        Acerto &lt; {thermometer.thresholdMinutes} min
                      </p>
                      <p className="mt-1 text-lg font-bold tracking-tight">
                        {formatAccuracyOrDash(thermometer.baselineAccuracyRate)}
                      </p>
                      <p className="text-xs text-muted-foreground">
                        {thermometer.baselineQuestionsAttempted} questões
                      </p>
                    </div>
                    <div className="rounded-lg border border-border/70 bg-background/80 p-3">
                      <p className="text-xs text-muted-foreground">
                        Acerto &ge; {thermometer.thresholdMinutes} min
                      </p>
                      <p className="mt-1 text-lg font-bold tracking-tight">
                        {formatAccuracyOrDash(thermometer.prolongedAccuracyRate)}
                      </p>
                      <p className="text-xs text-muted-foreground">
                        {thermometer.prolongedQuestionsAttempted} questões
                      </p>
                    </div>
                    <div className="rounded-lg border border-border/70 bg-background/80 p-3">
                      <p className="text-xs text-muted-foreground">Variação pós-{thermometer.thresholdMinutes} min</p>
                      <p className="mt-1 text-lg font-bold tracking-tight">
                        {formatDropPoints(thermometer.accuracyDropPoints)}
                      </p>
                    </div>
                  </div>

                  <p className="text-xs text-muted-foreground">{thermometer.message}</p>
                </section>
              );
            })()}
          </div>
        )
      )}
    </div>
  );
}
