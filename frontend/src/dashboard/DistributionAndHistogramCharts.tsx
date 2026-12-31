import { useState, type ReactNode } from "react";
import { BarChart3, CalendarDays, PieChart as PieChartIcon, Play, Search, X } from "lucide-react";
import { Link } from "react-router-dom";
import {
  Area,
  AreaChart,
  Bar,
  BarChart,
  CartesianGrid,
  Cell,
  Legend,
  Line,
  LineChart,
  Pie,
  PieChart,
  PolarAngleAxis,
  PolarGrid,
  PolarRadiusAxis,
  Radar,
  RadarChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";
import { Button } from "@/components/ui/button";
import {
  SHARED_CHART_TOOLTIP_STYLE,
  type ChartStyleOptionItem,
  type DistributionChartStyle,
  type HistogramChartStyle,
} from "@/dashboard/analyticsChartStyle";
import type {
  DailyStudyHours,
  DurationHistogramBin,
} from "@/dashboard/types";
import { cn } from "@/lib/utils";
import { formatOneDecimalPtBr as formatOneDecimal } from "@/study/fatigue";

export interface DistributionChartItem {
  key: string;
  name: string;
  color: string;
  totalDurationSeconds: number;
  totalMinutes: number;
  hours: number;
  percentage: number;
  sessionCount: number;
  questionsAttempted: number;
  questionsCorrect: number;
  accuracyRate: number | null;
}

export const STUDY_TYPE_COLORS: Record<"THEORY" | "REVIEW" | "QUESTIONS" | "LAW", string> = {
  QUESTIONS: "#2563EB",
  THEORY: "#0EA5E9",
  REVIEW: "#F59E0B",
  LAW: "#7C3AED",
};

function formatHoursMinutes(totalMinutes: number): string {
  const safeMinutes = Math.max(0, Math.round(totalMinutes));
  const hours = Math.floor(safeMinutes / 60);
  const mins = safeMinutes % 60;
  if (hours === 0) {
    return `${mins}m`;
  }
  return mins === 0 ? `${hours}h` : `${hours}h ${mins}m`;
}

function EmptyAnalyticsChartState({ message }: { message: string }) {
  return (
    <div className="flex flex-col items-center justify-center space-y-3 rounded-lg border border-dashed border-border p-8 text-center">
      <p className="text-sm font-medium text-foreground">{message}</p>
      <p className="text-xs text-muted-foreground">
        Conclua uma sessão no cronômetro para visualizar estas métricas aqui.
      </p>
      <Button asChild size="sm">
        <Link to="/foco">
          <Play className="size-4" aria-hidden="true" />
          Iniciar sessão de estudo
        </Link>
      </Button>
    </div>
  );
}

interface StyleSelectorGroupProps<T extends string> {
  ariaLabel: string;
  options: ReadonlyArray<ChartStyleOptionItem<T>>;
  selected: T;
  onSelect: (style: T) => void;
}

function StyleSelectorGroup<T extends string>({
  ariaLabel,
  options,
  selected,
  onSelect,
}: StyleSelectorGroupProps<T>) {
  return (
    <div
      role="group"
      aria-label={ariaLabel}
      className="inline-flex flex-wrap rounded-lg border border-border bg-muted/40 p-0.5"
    >
      {options.map((option) => {
        const isSelected = selected === option.value;
        return (
          <button
            key={option.value}
            type="button"
            aria-pressed={isSelected}
            onClick={() => onSelect(option.value)}
            className={cn(
              "rounded-md px-2.5 py-1 text-xs font-medium transition-colors",
              isSelected
                ? "bg-background text-foreground shadow-xs"
                : "text-muted-foreground hover:text-foreground",
            )}
          >
            {option.label}
          </button>
        );
      })}
    </div>
  );
}

interface StudyDistributionCardProps {
  sectionAriaLabel: string;
  title: string;
  subtitle: string;
  chartStyle: DistributionChartStyle;
  styleOptions: ReadonlyArray<ChartStyleOptionItem<DistributionChartStyle>>;
  onSelectStyle: (style: DistributionChartStyle) => void;
  items: DistributionChartItem[];
  totalMinutes: number;
  quickSwitchLabel?: string;
  onQuickSwitch?: () => void;
  enableFilter?: boolean;
  filterAriaLabel?: string;
  filterPlaceholder?: string;
  headerExtra?: ReactNode;
  omitSectionWrapper?: boolean;
}

export function StudyDistributionCard({
  sectionAriaLabel,
  title,
  subtitle,
  chartStyle,
  styleOptions,
  onSelectStyle,
  items,
  totalMinutes,
  quickSwitchLabel,
  onQuickSwitch,
  enableFilter = false,
  filterAriaLabel = "Filtrar item",
  filterPlaceholder = "Filtrar...",
  headerExtra,
  omitSectionWrapper = false,
}: StudyDistributionCardProps) {
  const [filterQuery, setFilterQuery] = useState("");
  const normalizedFilter = enableFilter ? filterQuery.trim().toLocaleLowerCase("pt-BR") : "";
  const allNonZeroItems = items.filter((item) => item.totalDurationSeconds > 0);
  const filteredItems = normalizedFilter
    ? items.filter((item) => item.name.toLocaleLowerCase("pt-BR").includes(normalizedFilter))
    : items;
  const nonZeroItems = filteredItems.filter((item) => item.totalDurationSeconds > 0);
  const radarData = nonZeroItems.map((item) => ({
    name: item.name,
    percentage: item.percentage,
    accuracyOrZero: item.accuracyRate ?? 0,
  }));

  const content = (
    <>
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="space-y-1">
          <div className="flex items-center gap-2">
            <PieChartIcon className="size-5 text-primary" aria-hidden="true" />
            <h2 className="text-lg font-semibold tracking-tight">{title}</h2>
          </div>
          <p className="text-xs text-muted-foreground">{subtitle}</p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          {enableFilter && allNonZeroItems.length > 0 && (
            <div className="relative flex items-center gap-1.5">
              <div className="relative">
                <Search
                  className="pointer-events-none absolute top-1/2 left-2.5 size-3.5 -translate-y-1/2 text-muted-foreground"
                  aria-hidden="true"
                />
                <input
                  type="search"
                  aria-label={filterAriaLabel}
                  placeholder={filterPlaceholder}
                  value={filterQuery}
                  onChange={(e) => setFilterQuery(e.target.value)}
                  className="h-8 w-44 rounded-md border border-input bg-background pr-2.5 pl-8 text-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
                />
              </div>
              {normalizedFilter.length > 0 && (
                <Button
                  type="button"
                  size="sm"
                  variant="ghost"
                  className="h-8 px-2 text-xs"
                  onClick={() => setFilterQuery("")}
                >
                  <X className="size-3.5" aria-hidden="true" />
                  Limpar filtro
                </Button>
              )}
            </div>
          )}
          {headerExtra}
          {quickSwitchLabel && onQuickSwitch && (
            <Button type="button" size="sm" variant="outline" onClick={onQuickSwitch}>
              {quickSwitchLabel}
            </Button>
          )}
          <StyleSelectorGroup
            ariaLabel="Estilo do gráfico"
            options={styleOptions}
            selected={chartStyle}
            onSelect={onSelectStyle}
          />
        </div>
      </div>

      {allNonZeroItems.length === 0 ? (
        <EmptyAnalyticsChartState message="Nenhuma sessão de estudo registrada neste período." />
      ) : nonZeroItems.length === 0 ? (
        <div className="flex flex-col items-center justify-center space-y-2 rounded-lg border border-dashed border-border p-8 text-center">
          <p className="text-sm font-medium text-foreground">
            Nenhum item encontrado para &ldquo;{filterQuery.trim()}&rdquo;.
          </p>
          <Button type="button" size="sm" variant="outline" onClick={() => setFilterQuery("")}>
            Limpar filtro
          </Button>
        </div>
      ) : (
        <div className="grid gap-6 lg:grid-cols-12">
          <div className="space-y-2 lg:col-span-7">
            <div className="flex items-center justify-between text-xs text-muted-foreground">
              <span>
                Tempo total no período:{" "}
                <strong className="text-foreground">{formatHoursMinutes(totalMinutes)}</strong>
              </span>
              <span>{nonZeroItems.length} categorias ativas</span>
            </div>

            <div className="h-72 w-full">
              <ResponsiveContainer
                width="100%"
                height={280}
                initialDimension={{ width: 640, height: 280 }}
              >
                {chartStyle === "pie" || chartStyle === "donut" ? (
                  <PieChart>
                    <Pie
                      data={nonZeroItems}
                      dataKey="totalDurationSeconds"
                      nameKey="name"
                      cx="50%"
                      cy="50%"
                      innerRadius={chartStyle === "donut" ? 56 : 0}
                      outerRadius={104}
                      paddingAngle={nonZeroItems.length > 1 ? 2 : 0}
                    >
                      {nonZeroItems.map((entry) => (
                        <Cell key={entry.key} fill={entry.color} />
                      ))}
                    </Pie>
                    <Tooltip
                      contentStyle={SHARED_CHART_TOOLTIP_STYLE}
                      formatter={(_value, _name, item) => {
                        const row = item?.payload as DistributionChartItem | undefined;
                        if (!row) {
                          return ["0m", title];
                        }
                        return [
                          `${formatHoursMinutes(row.totalMinutes)} (${formatOneDecimal(row.percentage)}%)`,
                          row.name,
                        ];
                      }}
                    />
                    <Legend wrapperStyle={{ fontSize: "12px" }} />
                  </PieChart>
                ) : chartStyle === "horizontalBar" ? (
                  <BarChart
                    data={nonZeroItems}
                    layout="vertical"
                    margin={{ top: 8, right: 20, left: 16, bottom: 4 }}
                  >
                    <CartesianGrid strokeDasharray="3 3" stroke="currentColor" strokeOpacity={0.16} horizontal={false} />
                    <XAxis
                      type="number"
                      tick={{ fontSize: 12, fill: "currentColor" }}
                      tickFormatter={(value: number) => `${value}%`}
                    />
                    <YAxis
                      type="category"
                      dataKey="name"
                      width={130}
                      tick={{ fontSize: 12, fill: "currentColor" }}
                    />
                    <Tooltip
                      contentStyle={SHARED_CHART_TOOLTIP_STYLE}
                      formatter={(_value, _name, item) => {
                        const row = item?.payload as DistributionChartItem | undefined;
                        if (!row) {
                          return ["0%", title];
                        }
                        return [
                          `${formatHoursMinutes(row.totalMinutes)} (${formatOneDecimal(row.percentage)}%)`,
                          row.name,
                        ];
                      }}
                    />
                    <Bar dataKey="percentage" name="Participação (%)" radius={[0, 4, 4, 0]}>
                      {nonZeroItems.map((entry) => (
                        <Cell key={entry.key} fill={entry.color} />
                      ))}
                    </Bar>
                  </BarChart>
                ) : chartStyle === "radar" ? (
                  <RadarChart data={radarData} cx="50%" cy="50%" outerRadius="72%">
                    <PolarGrid stroke="currentColor" strokeOpacity={0.2} />
                    <PolarAngleAxis dataKey="name" tick={{ fontSize: 11, fill: "currentColor" }} />
                    <PolarRadiusAxis domain={[0, 100]} tick={{ fontSize: 10, fill: "currentColor" }} />
                    <Radar
                      name="% do tempo"
                      dataKey="percentage"
                      stroke="#2563EB"
                      fill="#2563EB"
                      fillOpacity={0.32}
                    />
                    <Radar
                      name="Acerto (%)"
                      dataKey="accuracyOrZero"
                      stroke="#10B981"
                      fill="#10B981"
                      fillOpacity={0.18}
                    />
                    <Tooltip
                      contentStyle={SHARED_CHART_TOOLTIP_STYLE}
                      formatter={(value, name) => [`${formatOneDecimal(Number(value ?? 0))}%`, String(name)]}
                    />
                    <Legend wrapperStyle={{ fontSize: "12px" }} />
                  </RadarChart>
                ) : (
                  <BarChart
                    data={nonZeroItems}
                    margin={{ top: 8, right: 12, left: 0, bottom: 4 }}
                  >
                    <CartesianGrid strokeDasharray="3 3" stroke="currentColor" strokeOpacity={0.16} vertical={false} />
                    <XAxis dataKey="name" tick={{ fontSize: 12, fill: "currentColor" }} />
                    <YAxis
                      tick={{ fontSize: 12, fill: "currentColor" }}
                      width={42}
                      tickFormatter={(value: number) => `${value}h`}
                    />
                    <Tooltip
                      contentStyle={SHARED_CHART_TOOLTIP_STYLE}
                      formatter={(_value, _name, item) => {
                        const row = item?.payload as DistributionChartItem | undefined;
                        if (!row) {
                          return ["0h", title];
                        }
                        return [
                          `${formatHoursMinutes(row.totalMinutes)} (${formatOneDecimal(row.percentage)}%)`,
                          row.name,
                        ];
                      }}
                    />
                    <Bar dataKey="hours" name="Horas líquidas" radius={[4, 4, 0, 0]}>
                      {nonZeroItems.map((entry) => (
                        <Cell key={entry.key} fill={entry.color} />
                      ))}
                    </Bar>
                  </BarChart>
                )}
              </ResponsiveContainer>
            </div>
          </div>

          <ul className="space-y-2.5 lg:col-span-5">
            {filteredItems.map((item) => {
              const barWidth = Math.min(100, Math.max(0, item.percentage));
              return (
                <li
                  key={item.key}
                  className={cn(
                    "space-y-1.5 rounded-lg border border-border/70 p-3",
                    item.totalDurationSeconds === 0 && "opacity-60",
                  )}
                >
                  <div className="flex items-center justify-between gap-2 text-sm">
                    <span className="flex min-w-0 items-center gap-2 font-medium">
                      <span
                        className="size-2.5 shrink-0 rounded-full"
                        style={{ backgroundColor: item.color }}
                        aria-hidden="true"
                      />
                      <span className="truncate">{item.name}</span>
                    </span>
                    <span className="shrink-0 font-semibold text-foreground">
                      {formatHoursMinutes(item.totalMinutes)} ({formatOneDecimal(item.percentage)}%)
                    </span>
                  </div>

                  <div className="h-1.5 w-full overflow-hidden rounded-full bg-secondary">
                    <div
                      className="h-full transition-all"
                      style={{ width: `${barWidth}%`, backgroundColor: item.color }}
                    />
                  </div>

                  <div className="flex flex-wrap items-center justify-between gap-2 text-xs text-muted-foreground">
                    <span>
                      {item.sessionCount} {item.sessionCount === 1 ? "sessão" : "sessões"}
                    </span>
                    <span>
                      {item.accuracyRate !== null
                        ? `${formatOneDecimal(item.accuracyRate)}% de acerto (${item.questionsCorrect}/${item.questionsAttempted})`
                        : "Sem questões"}
                    </span>
                  </div>
                </li>
              );
            })}
          </ul>
        </div>
      )}
    </>
  );

  if (omitSectionWrapper) {
    return <div className="space-y-4">{content}</div>;
  }

  return (
    <section
      aria-label={sectionAriaLabel}
      data-chart-style={chartStyle}
      className="space-y-4 rounded-xl border border-border p-6"
    >
      {content}
    </section>
  );
}

interface DurationHistogramCardProps {
  chartStyle: HistogramChartStyle;
  styleOptions: ReadonlyArray<ChartStyleOptionItem<HistogramChartStyle>>;
  onSelectStyle: (style: HistogramChartStyle) => void;
  bins: DurationHistogramBin[];
}

export function DurationHistogramCard({
  chartStyle,
  styleOptions,
  onSelectStyle,
  bins,
}: DurationHistogramCardProps) {
  const totalSessions = bins.reduce((sum, bin) => sum + bin.sessionCount, 0);
  const metricKey = chartStyle === "percentageBar" ? "sessionPercentage" : "sessionCount";
  const metricName =
    chartStyle === "percentageBar" ? "% das sessões" : "Quantidade de sessões";

  return (
    <section
      aria-label="Histograma de duração das sessões"
      data-chart-style={chartStyle}
      className="space-y-4 rounded-xl border border-border p-6"
    >
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="space-y-1">
          <div className="flex items-center gap-2">
            <BarChart3 className="size-5 text-primary" aria-hidden="true" />
            <h2 className="text-lg font-semibold tracking-tight">
              Histograma de duração das sessões
            </h2>
          </div>
          <p className="text-xs text-muted-foreground">
            Distribuição de frequência das sessões concluídas por faixa de tempo contínuo.
          </p>
        </div>

        <StyleSelectorGroup
          ariaLabel="Estilo do histograma"
          options={styleOptions}
          selected={chartStyle}
          onSelect={onSelectStyle}
        />
      </div>

      {totalSessions === 0 ? (
        <EmptyAnalyticsChartState message="Nenhuma sessão de estudo registrada neste período." />
      ) : (
        <div className="space-y-4">
          <div className="h-72 w-full">
            <ResponsiveContainer
              width="100%"
              height={280}
              initialDimension={{ width: 640, height: 280 }}
            >
              {chartStyle === "line" ? (
                <LineChart data={bins} margin={{ top: 8, right: 12, left: 0, bottom: 4 }}>
                  <CartesianGrid strokeDasharray="3 3" stroke="currentColor" strokeOpacity={0.16} vertical={false} />
                  <XAxis dataKey="label" tick={{ fontSize: 12, fill: "currentColor" }} />
                  <YAxis allowDecimals={false} tick={{ fontSize: 12, fill: "currentColor" }} width={40} />
                  <Tooltip
                    contentStyle={SHARED_CHART_TOOLTIP_STYLE}
                    formatter={(value) => [`${Number(value ?? 0)} sessões`, "Frequência"]}
                  />
                  <Line
                    type="monotone"
                    dataKey="sessionCount"
                    name="Sessões"
                    stroke="#2563EB"
                    strokeWidth={2.5}
                    dot={{ r: 4 }}
                  />
                </LineChart>
              ) : chartStyle === "area" ? (
                <AreaChart data={bins} margin={{ top: 8, right: 12, left: 0, bottom: 4 }}>
                  <CartesianGrid strokeDasharray="3 3" stroke="currentColor" strokeOpacity={0.16} vertical={false} />
                  <XAxis dataKey="label" tick={{ fontSize: 12, fill: "currentColor" }} />
                  <YAxis allowDecimals={false} tick={{ fontSize: 12, fill: "currentColor" }} width={40} />
                  <Tooltip
                    contentStyle={SHARED_CHART_TOOLTIP_STYLE}
                    formatter={(value) => [`${Number(value ?? 0)} sessões`, "Frequência"]}
                  />
                  <Area
                    type="monotone"
                    dataKey="sessionCount"
                    name="Sessões"
                    stroke="#2563EB"
                    fill="#2563EB"
                    fillOpacity={0.2}
                    strokeWidth={2.5}
                  />
                </AreaChart>
              ) : (
                <BarChart
                  data={bins}
                  barCategoryGap={chartStyle === "histogram" ? "2%" : "18%"}
                  margin={{ top: 8, right: 12, left: 0, bottom: 4 }}
                >
                  <CartesianGrid strokeDasharray="3 3" stroke="currentColor" strokeOpacity={0.16} vertical={false} />
                  <XAxis dataKey="label" tick={{ fontSize: 12, fill: "currentColor" }} />
                  <YAxis
                    allowDecimals={chartStyle === "percentageBar"}
                    tick={{ fontSize: 12, fill: "currentColor" }}
                    width={42}
                    tickFormatter={(value: number) =>
                      chartStyle === "percentageBar" ? `${value}%` : `${value}`
                    }
                  />
                  <Tooltip
                    contentStyle={SHARED_CHART_TOOLTIP_STYLE}
                    formatter={(_value, _name, item) => {
                      const bin = item?.payload as DurationHistogramBin | undefined;
                      if (!bin) {
                        return ["0", metricName];
                      }
                      return [
                        `${bin.sessionCount} ${bin.sessionCount === 1 ? "sessão" : "sessões"} (${formatOneDecimal(bin.sessionPercentage)}%)`,
                        bin.label,
                      ];
                    }}
                  />
                  <Bar
                    dataKey={metricKey}
                    name={metricName}
                    fill={chartStyle === "percentageBar" ? "#10B981" : "#2563EB"}
                    radius={chartStyle === "histogram" ? [2, 2, 0, 0] : [4, 4, 0, 0]}
                  />
                </BarChart>
              )}
            </ResponsiveContainer>
          </div>

          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
            {bins.map((bin) => (
              <div
                key={bin.key}
                className="rounded-lg border border-border/70 bg-muted/20 p-3 space-y-1"
              >
                <div className="flex items-center justify-between text-xs text-muted-foreground">
                  <span className="font-semibold text-foreground">{bin.label}</span>
                  <span>{formatOneDecimal(bin.sessionPercentage)}%</span>
                </div>
                <p className="text-lg font-bold tracking-tight">
                  {bin.sessionCount} {bin.sessionCount === 1 ? "sessão" : "sessões"}
                </p>
                <p className="text-xs text-muted-foreground">
                  {formatOneDecimal(bin.totalHours)} h ·{" "}
                  {bin.accuracyRate !== null
                    ? `${formatOneDecimal(bin.accuracyRate)}% acerto`
                    : "Sem questões"}
                </p>
              </div>
            ))}
          </div>
        </div>
      )}
    </section>
  );
}

function formatDayShort(isoDate: string): string {
  const parts = isoDate.split("-");
  if (parts.length !== 3) {
    return isoDate;
  }
  return `${parts[2]}/${parts[1]}`;
}

function getHeatmapIntensity(totalMinutes: number): 0 | 1 | 2 | 3 {
  if (totalMinutes <= 0) {
    return 0;
  }
  if (totalMinutes < 60) {
    return 1;
  }
  if (totalMinutes < 120) {
    return 2;
  }
  return 3;
}

const HEATMAP_CELL_CLASSES: Record<0 | 1 | 2 | 3, string> = {
  0: "border-border/70 bg-muted/60 text-muted-foreground dark:bg-muted/35",
  1: "border-emerald-500/35 bg-emerald-500/25 text-emerald-900 dark:bg-emerald-500/30 dark:text-emerald-100",
  2: "border-emerald-500/55 bg-emerald-500/55 text-emerald-950 dark:bg-emerald-500/60 dark:text-emerald-50",
  3: "border-emerald-600/80 bg-emerald-600 text-white dark:border-emerald-300/60 dark:bg-emerald-400 dark:text-slate-950",
};

export function ConsistencyHeatmapCard({
  days,
}: {
  days: DailyStudyHours[];
}) {
  const activeDays = days.filter((day) => day.totalMinutes > 0).length;
  let longestStreak = 0;
  let currentStreak = 0;
  for (const day of days) {
    if (day.totalMinutes > 0) {
      currentStreak += 1;
      if (currentStreak > longestStreak) {
        longestStreak = currentStreak;
      }
    } else {
      currentStreak = 0;
    }
  }

  const compactGrid = days.length > 31;

  return (
    <section
      aria-label="Mapa de constância"
      className="space-y-3 rounded-xl border border-border p-6"
    >
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="space-y-0.5">
          <div className="flex items-center gap-2">
            <CalendarDays className="size-4 text-emerald-600 dark:text-emerald-400" aria-hidden="true" />
            <h2 className="text-base font-semibold tracking-tight">Mapa de constância</h2>
          </div>
          <p className="text-xs text-muted-foreground">
            Intensidade diária de horas líquidas registradas no período selecionado.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2 text-xs">
          <span className="rounded-full border border-emerald-500/30 bg-emerald-500/10 px-2.5 py-0.5 font-medium text-emerald-700 dark:text-emerald-300">
            {activeDays} de {days.length} dias ativos
          </span>
          {longestStreak > 0 && (
            <span className="rounded-full border border-border bg-muted/40 px-2.5 py-0.5 font-medium text-muted-foreground">
              Maior sequência: {longestStreak}d
            </span>
          )}
        </div>
      </div>

      {days.length === 0 ? (
        <p className="text-xs text-muted-foreground">
          Sem dias no período selecionado.
        </p>
      ) : (
        <div className="space-y-2.5">
          <div className="flex flex-wrap gap-1.5">
            {days.map((day) => {
              const intensity = getHeatmapIntensity(day.totalMinutes);
              const shortLabel = formatDayShort(day.date);
              const hoursLabel = formatHoursMinutes(day.totalMinutes);
              return (
                <div
                  key={day.date}
                  data-date={day.date}
                  data-intensity={intensity}
                  title={`${shortLabel}: ${hoursLabel}`}
                  aria-label={`${shortLabel}: ${hoursLabel}`}
                  className={cn(
                    "flex items-center justify-center rounded-md border font-medium transition-colors",
                    compactGrid ? "size-5 text-[9px]" : "h-8 min-w-11 px-2 text-[11px]",
                    HEATMAP_CELL_CLASSES[intensity],
                  )}
                >
                  {!compactGrid && shortLabel}
                </div>
              );
            })}
          </div>

          <div className="flex items-center justify-end gap-1.5 text-[11px] text-muted-foreground">
            <span>Menos</span>
            {([0, 1, 2, 3] as const).map((level) => (
              <span
                key={level}
                aria-hidden="true"
                className={cn("size-3 rounded-xs border", HEATMAP_CELL_CLASSES[level])}
              />
            ))}
            <span>Mais</span>
          </div>
        </div>
      )}
    </section>
  );
}
