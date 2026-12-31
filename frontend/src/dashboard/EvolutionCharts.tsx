import { BarChart3, Play, TrendingUp } from "lucide-react";
import type { ReactNode } from "react";
import { Link } from "react-router-dom";
import {
  Area,
  AreaChart,
  Bar,
  BarChart,
  CartesianGrid,
  ComposedChart,
  Legend,
  Line,
  LineChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";
import { Button } from "@/components/ui/button";
import {
  SHARED_CHART_TOOLTIP_STYLE,
  type ChartStyleOption,
} from "@/dashboard/analyticsChartStyle";
import { formatOneDecimalPtBr as formatOneDecimal } from "@/study/fatigue";

export interface EvolutionRow {
  label: string;
  tooltipLabel: string;
  totalMinutes: number;
  hours: number;
  accuracyRate: number | null;
}

interface SingleMetricChartProps {
  style: Exclude<ChartStyleOption, "composed">;
  data: EvolutionRow[];
  dataKey: "hours" | "accuracyRate";
  seriesName: string;
  color: string;
  unitSuffix: string;
  xAxisInterval: number;
  yDomain?: [number, number];
  connectNulls?: boolean;
  height?: number;
}

function SingleMetricChart({
  style,
  data,
  dataKey,
  seriesName,
  color,
  unitSuffix,
  xAxisInterval,
  yDomain,
  connectNulls = false,
  height = 280,
}: SingleMetricChartProps) {
  const sharedAxisAndTooltip = (
    <>
      <CartesianGrid strokeDasharray="3 3" stroke="currentColor" strokeOpacity={0.16} vertical={false} />
      <XAxis dataKey="label" tick={{ fontSize: 12, fill: "currentColor" }} interval={xAxisInterval} />
      <YAxis
        domain={yDomain}
        tick={{ fontSize: 12, fill: "currentColor" }}
        width={42}
        tickFormatter={(value: number) => `${value}${unitSuffix}`}
      />
      <Tooltip
        contentStyle={SHARED_CHART_TOOLTIP_STYLE}
        formatter={(value) => [
          `${formatOneDecimal(Number(value ?? 0))}${unitSuffix === "%" ? "%" : " h"}`,
          seriesName,
        ]}
        labelFormatter={(_label, payload) => {
          const row = payload?.[0]?.payload as EvolutionRow | undefined;
          return row?.tooltipLabel ?? String(_label);
        }}
      />
    </>
  );

  return (
    <ResponsiveContainer
      width="100%"
      height={height}
      initialDimension={{ width: 640, height }}
    >
      {style === "bar" ? (
        <BarChart data={data} margin={{ top: 8, right: 12, left: 0, bottom: 4 }}>
          {sharedAxisAndTooltip}
          <Bar dataKey={dataKey} name={seriesName} fill={color} radius={[4, 4, 0, 0]} />
        </BarChart>
      ) : style === "line" ? (
        <LineChart data={data} margin={{ top: 8, right: 12, left: 0, bottom: 4 }}>
          {sharedAxisAndTooltip}
          <Line
            type="monotone"
            dataKey={dataKey}
            name={seriesName}
            stroke={color}
            strokeWidth={2.5}
            dot={{ r: 3 }}
            connectNulls={connectNulls}
          />
        </LineChart>
      ) : (
        <AreaChart data={data} margin={{ top: 8, right: 12, left: 0, bottom: 4 }}>
          {sharedAxisAndTooltip}
          <Area
            type="monotone"
            dataKey={dataKey}
            name={seriesName}
            stroke={color}
            fill={color}
            fillOpacity={0.18}
            strokeWidth={2.5}
            dot={{ r: 2.5 }}
            connectNulls={connectNulls}
          />
        </AreaChart>
      )}
    </ResponsiveContainer>
  );
}

export interface HoursEvolutionCardProps {
  chartStyle: ChartStyleOption;
  granularity: "daily" | "weekly" | "monthly";
  chartAriaLabel: string;
  chartTitle: string;
  chartSubtitle: string;
  summaryNoun: string;
  seriesData: EvolutionRow[];
  seriesTotalHours: number;
  activePeriodsCount: number;
  xAxisInterval: number;
  granularityControls: ReactNode;
  styleControls: ReactNode;
}

export function HoursEvolutionCard({
  chartStyle,
  granularity,
  chartAriaLabel,
  chartTitle,
  chartSubtitle,
  summaryNoun,
  seriesData,
  seriesTotalHours,
  activePeriodsCount,
  xAxisInterval,
  granularityControls,
  styleControls,
}: HoursEvolutionCardProps) {
  const isComposed = chartStyle === "composed";
  const resolvedAriaLabel = isComposed
    ? "Evolução combinada de horas líquidas e acerto"
    : chartAriaLabel;
  const resolvedTitle = isComposed
    ? "Horas líquidas e taxa de acerto"
    : chartTitle;

  return (
    <section
      aria-label={resolvedAriaLabel}
      data-chart-style={chartStyle}
      className="space-y-4 rounded-xl border border-border p-6 lg:col-span-7"
    >
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold tracking-tight">{resolvedTitle}</h2>
          <p className="text-xs text-muted-foreground">{chartSubtitle}</p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          {granularityControls}
          {styleControls}
          <BarChart3 className="size-5 text-muted-foreground" aria-hidden="true" />
        </div>
      </div>

      {granularity !== "daily" && activePeriodsCount > 0 && (
        <p className="text-xs text-muted-foreground">
          Total no agrupamento:{" "}
          <strong className="text-foreground">{formatOneDecimal(seriesTotalHours)} h</strong> ·{" "}
          {activePeriodsCount} {summaryNoun}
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
          {isComposed ? (
            <ResponsiveContainer
              width="100%"
              height={280}
              initialDimension={{ width: 640, height: 280 }}
            >
              <ComposedChart
                data={seriesData}
                margin={{ top: 8, right: 12, left: 0, bottom: 4 }}
              >
                <CartesianGrid strokeDasharray="3 3" stroke="currentColor" strokeOpacity={0.16} vertical={false} />
                <XAxis dataKey="label" tick={{ fontSize: 12, fill: "currentColor" }} interval={xAxisInterval} />
                <YAxis
                  yAxisId="hours"
                  tick={{ fontSize: 12, fill: "currentColor" }}
                  width={42}
                  tickFormatter={(value: number) => `${value}h`}
                />
                <YAxis
                  yAxisId="accuracy"
                  orientation="right"
                  domain={[0, 100]}
                  tick={{ fontSize: 12, fill: "currentColor" }}
                  width={42}
                  tickFormatter={(value: number) => `${value}%`}
                />
                <Tooltip
                  contentStyle={SHARED_CHART_TOOLTIP_STYLE}
                  formatter={(value, name) => {
                    const numeric = Number(value ?? 0);
                    if (String(name).toLowerCase().includes("acerto")) {
                      return [`${formatOneDecimal(numeric)}%`, "Taxa de acerto"];
                    }
                    return [`${formatOneDecimal(numeric)} h`, "Horas líquidas"];
                  }}
                  labelFormatter={(_label, payload) => {
                    const row = payload?.[0]?.payload as EvolutionRow | undefined;
                    return row?.tooltipLabel ?? String(_label);
                  }}
                />
                <Legend wrapperStyle={{ fontSize: "12px" }} />
                <Bar
                  yAxisId="hours"
                  dataKey="hours"
                  name="Horas líquidas"
                  fill="#2563EB"
                  radius={[4, 4, 0, 0]}
                />
                <Line
                  yAxisId="accuracy"
                  type="monotone"
                  dataKey="accuracyRate"
                  name="Taxa de acerto"
                  stroke="#10B981"
                  strokeWidth={2.5}
                  dot={{ r: 3 }}
                  connectNulls
                />
              </ComposedChart>
            </ResponsiveContainer>
          ) : (
            <SingleMetricChart
              style={chartStyle}
              data={seriesData}
              dataKey="hours"
              seriesName="Horas líquidas"
              color="#2563EB"
              unitSuffix="h"
              xAxisInterval={xAxisInterval}
            />
          )}
        </div>
      )}
    </section>
  );
}

export interface AccuracyEvolutionCardProps {
  chartStyle: Exclude<ChartStyleOption, "composed">;
  accuracyTitle: string;
  seriesData: EvolutionRow[];
  accuracyPointsCount: number;
  latestAccuracyPoint: EvolutionRow | null;
  xAxisInterval: number;
}

export function AccuracyEvolutionCard({
  chartStyle,
  accuracyTitle,
  seriesData,
  accuracyPointsCount,
  latestAccuracyPoint,
  xAxisInterval,
}: AccuracyEvolutionCardProps) {
  return (
    <section
      aria-label="Evolução da taxa de acerto"
      data-chart-style={chartStyle}
      className="space-y-4 rounded-xl border border-border p-6"
    >
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <div className="flex items-center gap-2">
            <TrendingUp className="size-5 text-emerald-600" aria-hidden="true" />
            <h2 className="text-lg font-semibold tracking-tight">{accuracyTitle}</h2>
          </div>
          <p className="text-xs text-muted-foreground">
            Acompanhe a progressão dos seus acertos ao longo do tempo no agrupamento selecionado.
          </p>
        </div>

        {latestAccuracyPoint && latestAccuracyPoint.accuracyRate !== null && (
          <span className="inline-flex items-center rounded-full border border-emerald-500/30 bg-emerald-500/10 px-2.5 py-0.5 text-xs font-medium text-emerald-700 dark:text-emerald-300">
            Último registro: {latestAccuracyPoint.label} —{" "}
            {formatOneDecimal(latestAccuracyPoint.accuracyRate)}%
          </span>
        )}
      </div>

      {accuracyPointsCount === 0 ? (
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
          <SingleMetricChart
            style={chartStyle}
            data={seriesData}
            dataKey="accuracyRate"
            seriesName="Taxa de acerto"
            color="#10B981"
            unitSuffix="%"
            xAxisInterval={xAxisInterval}
            yDomain={[0, 100]}
            connectNulls
            height={240}
          />
        </div>
      )}
    </section>
  );
}
