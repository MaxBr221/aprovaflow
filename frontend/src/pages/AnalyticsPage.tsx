import { useEffect, useMemo, useState } from "react";
import {
  CheckCircle2,
  ChevronLeft,
  ChevronRight,
  Clock,
  Download,
  Gauge,
  Share2,
} from "lucide-react";
import { Link } from "react-router-dom";
import { getMyEntitlements } from "@/auth/entitlementsApi";
import { useAuth } from "@/auth/AuthContext";
import { useProCheckout } from "@/auth/useProCheckout";
import type { PlanEntitlements } from "@/auth/types";
import {
  CHART_STYLE_OPTIONS,
  HISTOGRAM_CHART_STYLE_OPTIONS,
  STUDY_TYPE_CHART_STYLE_OPTIONS,
  SUBJECT_CHART_STYLE_OPTIONS,
  loadSavedChartStyle,
  loadSavedHistogramChartStyle,
  loadSavedStudyTypeChartStyle,
  loadSavedSubjectChartStyle,
  saveChartStyle,
  saveHistogramChartStyle,
  saveStudyTypeChartStyle,
  saveSubjectChartStyle,
  type AnalyticsViewTab,
  type ChartStyleOption,
  type DistributionChartStyle,
  type HistogramChartStyle,
} from "@/dashboard/analyticsChartStyle";
import { getAnalytics } from "@/dashboard/analyticsApi";
import { exportStudySessionsCsv } from "@/dashboard/exportCsv";
import {
  ConsistencyHeatmapCard,
  DurationHistogramCard,
  STUDY_TYPE_COLORS,
  StudyDistributionCard,
  type DistributionChartItem,
} from "@/dashboard/DistributionAndHistogramCharts";
import { StackedTimelineCard } from "@/dashboard/StackedTimelineCard";
import { StudyCalendarCard } from "@/dashboard/StudyCalendarCard";
import { TopicBreakdownCard } from "@/dashboard/TopicBreakdownCard";
import { WeeklyShareCardModal } from "@/dashboard/WeeklyShareCardModal";
import { MockExamsPanel } from "@/mockexam/MockExamsPanel";
import {
  AccuracyEvolutionCard,
  HoursEvolutionCard,
  type EvolutionRow,
} from "@/dashboard/EvolutionCharts";
import type { AnalyticsRangeQuery, AnalyticsResponse } from "@/dashboard/types";
import { Button } from "@/components/ui/button";
import { PageLoadingSkeleton } from "@/components/ui/PageLoadingSkeleton";
import { useOptionalToast } from "@/components/ui/ToastContext";
import { extractApiErrorMessage } from "@/lib/api";
import { readUserStorage, writeUserStorage } from "@/lib/persistedState";
import { cn } from "@/lib/utils";
import { listStudySessions } from "@/study/sessionsApi";
import { formatOneDecimalPtBr as formatOneDecimal } from "@/study/fatigue";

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
  { value: "all", label: "Total", daysLabel: "todo o histórico", proOnly: true },
  { value: "custom", label: "Customizar", daysLabel: "período personalizado", proOnly: true },
];

function shiftIsoDate(isoDate: string, deltaDays: number): string {
  const parsed = new Date(`${isoDate}T12:00:00Z`);
  if (Number.isNaN(parsed.getTime())) {
    return isoDate;
  }
  parsed.setUTCDate(parsed.getUTCDate() + deltaDays);
  return parsed.toISOString().slice(0, 10);
}

function diffDaysInclusive(startIso: string, endIso: string): number {
  const start = new Date(`${startIso}T12:00:00Z`);
  const end = new Date(`${endIso}T12:00:00Z`);
  if (Number.isNaN(start.getTime()) || Number.isNaN(end.getTime())) {
    return 7;
  }
  return Math.max(1, Math.round((end.getTime() - start.getTime()) / 86_400_000) + 1);
}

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
    return "text-red-700 dark:text-red-300";
  }
  if (accuracyRate < 80) {
    return "text-amber-800 dark:text-amber-300";
  }
  return "text-emerald-700 dark:text-emerald-300";
}

const ANALYTICS_VIEW_TABS: ReadonlyArray<{
  key: AnalyticsViewTab;
  label: string;
}> = [
  { key: "evolution", label: "Evolução" },
  { key: "timeline", label: "Linha do Tempo" },
  { key: "studyType", label: "Tipo de Estudo" },
  { key: "subjects", label: "Matérias" },
  { key: "histogram", label: "Histograma" },
  { key: "calendar", label: "Calendário" },
];

interface PersistedAnalyticsNav {
  range?: AnalyticsRangeQuery;
  activeTab?: AnalyticsViewTab;
  subjectViewMode?: "subjects" | "topics";
  granularity?: EvolutionGranularity;
  windowStartDate?: string;
  windowEndDate?: string;
  periodOffset?: number;
}

const VALID_ANALYTICS_TABS: ReadonlySet<AnalyticsViewTab> = new Set([
  "evolution",
  "timeline",
  "studyType",
  "subjects",
  "histogram",
  "calendar",
]);

const VALID_GRANULARITIES: ReadonlySet<EvolutionGranularity> = new Set([
  "daily",
  "weekly",
  "monthly",
]);

export function AnalyticsPage() {
  const { user } = useAuth();
  const { showToast } = useOptionalToast();
  const initialIsPro = user?.planType === "PRO";
  const initialNav = readUserStorage<PersistedAnalyticsNav>("analytics_nav", user?.id);
  const [range, setRange] = useState<AnalyticsRangeQuery>(() =>
    initialIsPro && initialNav?.range ? initialNav.range : "week",
  );
  const [windowStartDate, setWindowStartDate] = useState<string | undefined>(() =>
    initialIsPro && typeof initialNav?.windowStartDate === "string"
      ? initialNav.windowStartDate
      : undefined,
  );
  const [windowEndDate, setWindowEndDate] = useState<string | undefined>(() =>
    initialIsPro && typeof initialNav?.windowEndDate === "string"
      ? initialNav.windowEndDate
      : undefined,
  );
  const [periodOffset, setPeriodOffset] = useState<number>(() =>
    initialIsPro && typeof initialNav?.periodOffset === "number" ? initialNav.periodOffset : 0,
  );
  const [showCustomForm, setShowCustomForm] = useState(false);
  const [customStartInput, setCustomStartInput] = useState("");
  const [customEndInput, setCustomEndInput] = useState("");
  const [activeTab, setActiveTab] = useState<AnalyticsViewTab>(() =>
    initialNav?.activeTab && VALID_ANALYTICS_TABS.has(initialNav.activeTab)
      ? initialNav.activeTab
      : "evolution",
  );
  const [subjectViewMode, setSubjectViewMode] = useState<"subjects" | "topics">(() =>
    initialNav?.subjectViewMode === "topics" ? "topics" : "subjects",
  );
  const [shareModalOpen, setShareModalOpen] = useState(false);
  const [exportingCsv, setExportingCsv] = useState(false);
  const [granularity, setGranularity] = useState<EvolutionGranularity>(() =>
    initialNav?.granularity && VALID_GRANULARITIES.has(initialNav.granularity)
      ? initialNav.granularity
      : "daily",
  );
  const [chartStyle, setChartStyle] = useState<ChartStyleOption>(() => loadSavedChartStyle());
  const [studyTypeChartStyle, setStudyTypeChartStyle] = useState<DistributionChartStyle>(() =>
    loadSavedStudyTypeChartStyle(),
  );
  const [subjectChartStyle, setSubjectChartStyle] = useState<DistributionChartStyle>(() =>
    loadSavedSubjectChartStyle(),
  );
  const [histogramChartStyle, setHistogramChartStyle] = useState<HistogramChartStyle>(() =>
    loadSavedHistogramChartStyle(),
  );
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
    const base = new Set<AnalyticsRangeQuery>(
      entitlements?.allowedAnalyticsRanges ??
        (isPro ? ["week", "month", "quarter", "year"] : ["week"]),
    );
    if (isPro) {
      base.add("all");
      base.add("custom");
    }
    return base;
  }, [entitlements, isPro]);

  useEffect(() => {
    if (!user?.id) {
      return;
    }
    writeUserStorage("analytics_nav", user.id, {
      range,
      activeTab,
      subjectViewMode,
      granularity,
      windowStartDate,
      windowEndDate,
      periodOffset,
    } satisfies PersistedAnalyticsNav);
  }, [user?.id, range, activeTab, subjectViewMode, granularity, windowStartDate, windowEndDate, periodOffset]);

  useEffect(() => {
    if (!isPro && range !== "week") {
      setRange("week");
      setWindowStartDate(undefined);
      setWindowEndDate(undefined);
      setPeriodOffset(0);
    }
  }, [isPro, range]);

  useEffect(() => {
    const controller = new AbortController();

    async function load() {
      try {
        setLoading(true);
        setErrorMessage(null);
        const hasWindow = Boolean(windowStartDate && windowEndDate);
        const response = await getAnalytics(
          range,
          hasWindow
            ? {
                startDate: windowStartDate,
                endDate: windowEndDate,
                signal: controller.signal,
              }
            : controller.signal,
        );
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
  }, [range, windowStartDate, windowEndDate]);

  function handleSelectRangeOption(nextRange: AnalyticsRangeQuery) {
    if (nextRange === "custom") {
      setShowCustomForm(true);
      setCustomStartInput((prev) => prev || windowStartDate || data?.startDate || "");
      setCustomEndInput((prev) => prev || windowEndDate || data?.endDate || "");
      return;
    }
    setShowCustomForm(false);
    setWindowStartDate(undefined);
    setWindowEndDate(undefined);
    setPeriodOffset(0);
    setRange(nextRange);
  }

  function handleApplyCustomRange(event: React.FormEvent) {
    event.preventDefault();
    if (!customStartInput || !customEndInput) {
      setErrorMessage("Informe as datas de início e fim para o período personalizado.");
      return;
    }
    if (customStartInput > customEndInput) {
      setErrorMessage("A data inicial deve ser anterior ou igual à data final.");
      return;
    }
    setErrorMessage(null);
    setPeriodOffset(0);
    setWindowStartDate(customStartInput);
    setWindowEndDate(customEndInput);
    setRange("custom");
  }

  function handleStepPeriod(direction: -1 | 1) {
    if (!data || !isPro || range === "all" || range === "custom") {
      return;
    }
    if (direction === 1 && periodOffset <= 1) {
      setWindowStartDate(undefined);
      setWindowEndDate(undefined);
      setPeriodOffset(0);
      return;
    }
    const spanDays = diffDaysInclusive(data.startDate, data.endDate);
    const delta = direction * spanDays;
    setWindowStartDate(shiftIsoDate(data.startDate, delta));
    setWindowEndDate(shiftIsoDate(data.endDate, delta));
    setPeriodOffset((prev) => Math.max(0, prev - direction));
  }

  async function handleExportCsv() {
    if (!data || exportingCsv) {
      return;
    }
    setExportingCsv(true);
    try {
      const sessions = await listStudySessions();
      const result = exportStudySessionsCsv(sessions, {
        isPro,
        referenceEndDate: data.endDate,
        startDate: range === "all" ? undefined : data.startDate,
        endDate: range === "all" ? undefined : data.endDate,
        rangeKey: range,
      });
      showToast({
        variant: "success",
        title: "CSV exportado",
        description: `${result.exportedCount} sessões incluídas em ${result.filename}.`,
      });
    } catch (err) {
      showToast({
        variant: "error",
        title: "Falha ao exportar CSV",
        description: extractApiErrorMessage(err, "Não foi possível gerar o arquivo CSV."),
      });
    } finally {
      setExportingCsv(false);
    }
  }

  const granularityMeta = useMemo(
    () => GRANULARITY_OPTIONS.find((item) => item.value === granularity) ?? GRANULARITY_OPTIONS[0],
    [granularity],
  );

  const seriesData = useMemo<EvolutionRow[]>(() => {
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

  function handleSelectChartStyle(nextStyle: ChartStyleOption) {
    setChartStyle(nextStyle);
    saveChartStyle(nextStyle);
  }

  function handleSelectStudyTypeChartStyle(nextStyle: DistributionChartStyle) {
    setStudyTypeChartStyle(nextStyle);
    saveStudyTypeChartStyle(nextStyle);
  }

  function handleSelectSubjectChartStyle(nextStyle: DistributionChartStyle) {
    setSubjectChartStyle(nextStyle);
    saveSubjectChartStyle(nextStyle);
  }

  function handleSelectHistogramChartStyle(nextStyle: HistogramChartStyle) {
    setHistogramChartStyle(nextStyle);
    saveHistogramChartStyle(nextStyle);
  }

  const subjectDistributionItems = useMemo<DistributionChartItem[]>(
    () =>
      (data?.hoursBySubject ?? []).map((item) => ({
        key: item.subjectId,
        name: item.subjectName,
        color: item.subjectColorHex,
        totalDurationSeconds: item.totalDurationSeconds,
        totalMinutes: item.totalMinutes,
        hours: item.hours,
        percentage: item.percentage,
        sessionCount: item.sessionCount,
        questionsAttempted: item.questionsAttempted,
        questionsCorrect: item.questionsCorrect,
        accuracyRate: item.accuracyRate,
      })),
    [data],
  );

  const studyTypeDistributionItems = useMemo<DistributionChartItem[]>(
    () =>
      (data?.hoursByStudyType ?? []).map((item) => ({
        key: item.studyType,
        name: item.label,
        color: STUDY_TYPE_COLORS[item.studyType] ?? "#2563EB",
        totalDurationSeconds: item.totalDurationSeconds,
        totalMinutes: item.totalMinutes,
        hours: item.hours,
        percentage: item.percentage,
        sessionCount: item.sessionCount,
        questionsAttempted: item.questionsAttempted,
        questionsCorrect: item.questionsCorrect,
        accuracyRate: item.accuracyRate,
      })),
    [data],
  );

  const xAxisInterval =
    granularity === "daily"
      ? range === "week"
        ? 0
        : range === "month"
          ? 4
          : range === "quarter"
            ? 14
            : 45
      : 0;

  const hoursChartSubtitle =
    granularity === "daily"
      ? `Distribuição diária no período selecionado (${RANGE_OPTIONS.find((item) => item.value === range)?.daysLabel ?? "últimos 7 dias"}).`
      : granularity === "weekly"
        ? "Evolução agregada das últimas 12 semanas (liberada em todos os planos)."
        : "Evolução agregada dos últimos 12 meses (liberada em todos os planos).";

  const activeRangeDaysLabel =
    RANGE_OPTIONS.find((item) => item.value === range)?.daysLabel ?? "período selecionado";

  const subjectTopicToggle = (
    <div
      role="group"
      aria-label="Modo de detalhamento"
      className="inline-flex rounded-lg border border-border bg-muted/40 p-0.5"
    >
      <button
        type="button"
        aria-pressed={subjectViewMode === "subjects"}
        onClick={() => setSubjectViewMode("subjects")}
        className={cn(
          "rounded-md px-2.5 py-1 text-xs font-medium transition-colors",
          subjectViewMode === "subjects"
            ? "bg-background text-foreground shadow-xs"
            : "text-muted-foreground hover:text-foreground",
        )}
      >
        Matérias
      </button>
      <button
        type="button"
        aria-pressed={subjectViewMode === "topics"}
        onClick={() => setSubjectViewMode("topics")}
        className={cn(
          "rounded-md px-2.5 py-1 text-xs font-medium transition-colors",
          subjectViewMode === "topics"
            ? "bg-background text-foreground shadow-xs"
            : "text-muted-foreground hover:text-foreground",
        )}
      >
        Tópicos
      </button>
    </div>
  );

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div className="space-y-1">
          <h1 className="text-2xl font-bold tracking-tight">Desempenho</h1>
          <p className="text-sm text-muted-foreground">
            Horas líquidas, ranking de acerto por matéria e evolução no ritmo de estudos.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <Button
            type="button"
            size="sm"
            variant="outline"
            disabled={!data}
            onClick={() => setShareModalOpen(true)}
          >
            <Share2 className="size-3.5" aria-hidden="true" />
            Compartilhar resumo
          </Button>
          <Button
            type="button"
            size="sm"
            variant="outline"
            disabled={!data || exportingCsv}
            onClick={() => void handleExportCsv()}
          >
            <Download className="size-3.5" aria-hidden="true" />
            {exportingCsv ? "Exportando..." : "Exportar CSV"}
          </Button>
        </div>
      </div>

      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex flex-wrap items-center gap-2" role="group" aria-label="Filtro de período">
          {RANGE_OPTIONS.map((option) => {
            const active =
              option.value === "custom"
                ? showCustomForm || range === "custom"
                : !showCustomForm && range === option.value;
            const allowed = allowedRanges.has(option.value);
            return (
              <Button
                key={option.value}
                type="button"
                size="sm"
                variant={active ? "default" : "outline"}
                aria-pressed={active}
                disabled={!allowed}
                onClick={() => handleSelectRangeOption(option.value)}
              >
                <span>{option.label}</span>
                {option.proOnly && !allowed && (
                  <span className="rounded bg-amber-500/15 px-1 text-[10px] font-semibold text-amber-800 dark:text-amber-300">
                    Pro
                  </span>
                )}
              </Button>
            );
          })}
        </div>

        <div className="flex items-center gap-1.5">
          <Button
            type="button"
            size="sm"
            variant="outline"
            aria-label="Período anterior"
            disabled={!isPro || range === "all" || range === "custom" || !data}
            onClick={() => handleStepPeriod(-1)}
          >
            <ChevronLeft className="size-4" aria-hidden="true" />
          </Button>
          <Button
            type="button"
            size="sm"
            variant="outline"
            aria-label="Próximo período"
            disabled={!isPro || range === "all" || range === "custom" || periodOffset <= 0}
            onClick={() => handleStepPeriod(1)}
          >
            <ChevronRight className="size-4" aria-hidden="true" />
          </Button>
        </div>
      </div>

      {showCustomForm && isPro && (
        <form
          onSubmit={handleApplyCustomRange}
          className="flex flex-wrap items-end gap-3 rounded-lg border border-border bg-muted/20 p-3"
        >
          <div className="space-y-1">
            <label htmlFor="custom-range-start" className="block text-xs font-medium">
              Início do período
            </label>
            <input
              id="custom-range-start"
              type="date"
              value={customStartInput}
              onChange={(event) => setCustomStartInput(event.target.value)}
              className="h-8 rounded-md border border-input bg-background px-2.5 text-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
            />
          </div>
          <div className="space-y-1">
            <label htmlFor="custom-range-end" className="block text-xs font-medium">
              Final do período
            </label>
            <input
              id="custom-range-end"
              type="date"
              value={customEndInput}
              onChange={(event) => setCustomEndInput(event.target.value)}
              className="h-8 rounded-md border border-input bg-background px-2.5 text-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
            />
          </div>
          <Button type="submit" size="sm">
            Aplicar período
          </Button>
        </form>
      )}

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

            <div
              role="tablist"
              aria-label="Visualizações de desempenho"
              className="flex flex-wrap gap-2 border-b border-border pb-2"
            >
              {ANALYTICS_VIEW_TABS.map((tab) => {
                const selected = activeTab === tab.key;
                return (
                  <button
                    key={tab.key}
                    id={`analytics-tab-${tab.key}`}
                    type="button"
                    role="tab"
                    aria-selected={selected}
                    aria-controls={`analytics-panel-${tab.key}`}
                    onClick={() => setActiveTab(tab.key)}
                    className={cn(
                      "rounded-lg border px-3.5 py-2 text-sm font-medium transition-colors",
                      selected
                        ? "border-primary bg-primary text-primary-foreground shadow-xs"
                        : "border-border bg-background text-muted-foreground hover:bg-accent hover:text-foreground",
                    )}
                  >
                    {tab.label}
                  </button>
                );
              })}
            </div>

            {activeTab === "evolution" && (
              <div
                id="analytics-panel-evolution"
                role="tabpanel"
                aria-labelledby="analytics-tab-evolution"
                className="space-y-6"
              >
                <div className="grid gap-6 lg:grid-cols-12">
                  <HoursEvolutionCard
                    chartStyle={chartStyle}
                    granularity={granularity}
                    chartAriaLabel={granularityMeta.chartAriaLabel}
                    chartTitle={granularityMeta.chartTitle}
                    chartSubtitle={hoursChartSubtitle}
                    summaryNoun={granularityMeta.summaryNoun}
                    seriesData={seriesData}
                    seriesTotalHours={seriesTotalHours}
                    activePeriodsCount={activePeriodsCount}
                    xAxisInterval={xAxisInterval}
                    granularityControls={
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
                    }
                    styleControls={
                      <div
                        role="group"
                        aria-label="Estilo do gráfico"
                        className="inline-flex rounded-lg border border-border bg-muted/40 p-0.5"
                      >
                        {CHART_STYLE_OPTIONS.map((option) => {
                          const selected = chartStyle === option.value;
                          return (
                            <button
                              key={option.value}
                              type="button"
                              aria-pressed={selected}
                              onClick={() => handleSelectChartStyle(option.value)}
                              className={cn(
                                "rounded-md px-2.5 py-1 text-xs font-medium transition-colors",
                                selected
                                  ? "bg-background text-foreground shadow-xs"
                                  : "text-muted-foreground hover:text-foreground",
                              )}
                            >
                              {option.label}
                            </button>
                          );
                        })}
                      </div>
                    }
                  />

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

                {chartStyle !== "composed" && (
                  <AccuracyEvolutionCard
                    chartStyle={chartStyle}
                    accuracyTitle={granularityMeta.accuracyTitle}
                    seriesData={seriesData}
                    accuracyPointsCount={accuracyPoints.length}
                    latestAccuracyPoint={latestAccuracyPoint}
                    xAxisInterval={xAxisInterval}
                  />
                )}

                <ConsistencyHeatmapCard days={data.dailyHours} />
              </div>
            )}

            {activeTab === "timeline" && (
              <div
                id="analytics-panel-timeline"
                role="tabpanel"
                aria-labelledby="analytics-tab-timeline"
              >
                <StackedTimelineCard
                  buckets={data.stackedTimeline ?? []}
                  rangeDescription={activeRangeDaysLabel}
                />
              </div>
            )}

            {activeTab === "studyType" && (
              <div
                id="analytics-panel-studyType"
                role="tabpanel"
                aria-labelledby="analytics-tab-studyType"
              >
                <StudyDistributionCard
                  sectionAriaLabel="Distribuição por tipo de estudo"
                  title="Distribuição por tipo de estudo"
                  subtitle="Proporção do tempo dedicado entre Teoria, Revisão, Questões e Lei Seca."
                  chartStyle={studyTypeChartStyle}
                  styleOptions={STUDY_TYPE_CHART_STYLE_OPTIONS}
                  onSelectStyle={handleSelectStudyTypeChartStyle}
                  items={studyTypeDistributionItems}
                  totalMinutes={Math.round(data.totalDurationSeconds / 60)}
                  quickSwitchLabel="Ver por Matérias"
                  onQuickSwitch={() => setActiveTab("subjects")}
                />
              </div>
            )}

            {activeTab === "subjects" && (
              <div
                id="analytics-panel-subjects"
                role="tabpanel"
                aria-labelledby="analytics-tab-subjects"
              >
                <section
                  aria-label="Distribuição por matéria"
                  data-chart-style={
                    subjectViewMode === "subjects" ? subjectChartStyle : "topics"
                  }
                  className="space-y-4 rounded-xl border border-border p-6"
                >
                  {subjectViewMode === "subjects" ? (
                    <StudyDistributionCard
                      omitSectionWrapper
                      sectionAriaLabel="Distribuição por matéria"
                      title="Tempo e equilíbrio por matéria"
                      subtitle="Distribuição das horas líquidas por matéria (incluindo teoria sem questões) e radar de equilíbrio."
                      chartStyle={subjectChartStyle}
                      styleOptions={SUBJECT_CHART_STYLE_OPTIONS}
                      onSelectStyle={handleSelectSubjectChartStyle}
                      items={subjectDistributionItems}
                      totalMinutes={Math.round(data.totalDurationSeconds / 60)}
                      quickSwitchLabel="Ver por Tipo de Estudo"
                      onQuickSwitch={() => setActiveTab("studyType")}
                      enableFilter
                      filterAriaLabel="Filtrar matéria"
                      filterPlaceholder="Filtrar matéria..."
                      headerExtra={subjectTopicToggle}
                    />
                  ) : (
                    <TopicBreakdownCard
                      topics={data.hoursByTopic ?? []}
                      subjects={data.hoursBySubject ?? []}
                      headerExtra={subjectTopicToggle}
                    />
                  )}
                </section>
              </div>
            )}

            {activeTab === "histogram" && (
              <div
                id="analytics-panel-histogram"
                role="tabpanel"
                aria-labelledby="analytics-tab-histogram"
              >
                <DurationHistogramCard
                  chartStyle={histogramChartStyle}
                  styleOptions={HISTOGRAM_CHART_STYLE_OPTIONS}
                  onSelectStyle={handleSelectHistogramChartStyle}
                  bins={data.durationHistogram ?? []}
                />
              </div>
            )}

            {activeTab === "calendar" && (
              <div
                id="analytics-panel-calendar"
                role="tabpanel"
                aria-labelledby="analytics-tab-calendar"
              >
                <StudyCalendarCard
                  endDate={data.endDate}
                  isPro={isPro}
                  onRequirePro={() => {
                    showToast({
                      variant: "info",
                      title: "Histórico completo do calendário é do Pro",
                      description:
                        "No plano Free você navega pelos últimos 7 dias. Assine o Pro para acessar todos os meses anteriores.",
                    });
                  }}
                />
              </div>
            )}
          </div>
        )
      )}

      {!(loading && !data) && <MockExamsPanel />}

      {data && (
        <WeeklyShareCardModal
          open={shareModalOpen}
          analytics={data}
          streakDays={user?.currentStreakDays ?? 0}
          onClose={() => setShareModalOpen(false)}
        />
      )}
    </div>
  );
}
