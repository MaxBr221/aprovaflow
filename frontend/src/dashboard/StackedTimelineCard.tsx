import { Layers, Play } from "lucide-react";
import { Link } from "react-router-dom";
import {
  Bar,
  BarChart,
  CartesianGrid,
  Legend,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";
import { Button } from "@/components/ui/button";
import { SHARED_CHART_TOOLTIP_STYLE } from "@/dashboard/analyticsChartStyle";
import type { TimelineBucket } from "@/dashboard/types";
import { formatOneDecimalPtBr } from "@/study/fatigue";

interface SubjectSeriesMeta {
  subjectId: string;
  subjectName: string;
  subjectColorHex: string;
  totalMinutes: number;
}

interface StackedTimelineCardProps {
  buckets: TimelineBucket[];
  rangeDescription: string;
}

export function StackedTimelineCard({
  buckets,
  rangeDescription,
}: StackedTimelineCardProps) {
  const subjectTotals = new Map<string, SubjectSeriesMeta>();
  for (const bucket of buckets) {
    for (const seg of bucket.segments) {
      const existing = subjectTotals.get(seg.subjectId);
      if (existing) {
        existing.totalMinutes += seg.totalMinutes;
      } else {
        subjectTotals.set(seg.subjectId, {
          subjectId: seg.subjectId,
          subjectName: seg.subjectName,
          subjectColorHex: seg.subjectColorHex || "#2563EB",
          totalMinutes: seg.totalMinutes,
        });
      }
    }
  }

  const series = Array.from(subjectTotals.values()).sort(
    (a, b) => b.totalMinutes - a.totalMinutes,
  );
  const totalMinutes = buckets.reduce((sum, bucket) => sum + bucket.totalMinutes, 0);

  const chartData = buckets.map((bucket) => {
    const row: Record<string, string | number> = {
      label: bucket.label,
      tooltipTitle: `${bucket.label} (${bucket.startDate} a ${bucket.endDate})`,
      totalHours: bucket.totalHours,
    };
    for (const item of series) {
      row[item.subjectId] = 0;
    }
    for (const seg of bucket.segments) {
      row[seg.subjectId] = seg.hours;
    }
    return row;
  });

  const xAxisInterval =
    chartData.length > 20 ? 3 : chartData.length > 10 ? 1 : 0;

  return (
    <section
      aria-label="Linha do tempo por matéria"
      className="space-y-4 rounded-xl border border-border p-6"
    >
      <div className="space-y-1">
        <div className="flex items-center gap-2">
          <Layers className="size-5 text-primary" aria-hidden="true" />
          <h2 className="text-lg font-semibold tracking-tight">
            Linha do tempo empilhada por matéria
          </h2>
        </div>
        <p className="text-xs text-muted-foreground">
          Composição das suas horas líquidas em {rangeDescription}, empilhada por matéria.
        </p>
      </div>

      {chartData.length === 0 || totalMinutes === 0 || series.length === 0 ? (
        <div className="flex flex-col items-center justify-center space-y-3 rounded-lg border border-dashed border-border p-8 text-center">
          <p className="text-sm font-medium text-foreground">
            Nenhuma sessão registrada para compor a linha do tempo neste período.
          </p>
          <p className="text-xs text-muted-foreground">
            Conclua uma sessão no cronômetro para comparar suas matérias ao longo do tempo.
          </p>
          <Button asChild size="sm">
            <Link to="/foco">
              <Play className="size-4" aria-hidden="true" />
              Iniciar sessão de estudo
            </Link>
          </Button>
        </div>
      ) : (
        <div className="h-[300px] w-full">
          <ResponsiveContainer
            width="100%"
            height={300}
            initialDimension={{ width: 640, height: 300 }}
          >
            <BarChart
              data={chartData}
              margin={{ top: 8, right: 12, left: 0, bottom: 4 }}
            >
              <CartesianGrid
                strokeDasharray="3 3"
                stroke="currentColor"
                strokeOpacity={0.16}
                vertical={false}
              />
              <XAxis
                dataKey="label"
                tick={{ fontSize: 12, fill: "currentColor" }}
                interval={xAxisInterval}
              />
              <YAxis
                tick={{ fontSize: 12, fill: "currentColor" }}
                width={42}
                tickFormatter={(value: number) => `${value}h`}
              />
              <Tooltip
                contentStyle={SHARED_CHART_TOOLTIP_STYLE}
                formatter={(value, name) => [
                  `${formatOneDecimalPtBr(Number(value ?? 0))} h`,
                  String(name),
                ]}
                labelFormatter={(_label, payload) => {
                  const first = payload?.[0]?.payload as
                    | { tooltipTitle?: string }
                    | undefined;
                  return first?.tooltipTitle ?? String(_label);
                }}
              />
              <Legend wrapperStyle={{ fontSize: "12px" }} />
              {series.map((item, index) => (
                <Bar
                  key={item.subjectId}
                  dataKey={item.subjectId}
                  name={item.subjectName}
                  stackId="subjects"
                  fill={item.subjectColorHex}
                  radius={index === series.length - 1 ? [4, 4, 0, 0] : [0, 0, 0, 0]}
                />
              ))}
            </BarChart>
          </ResponsiveContainer>
        </div>
      )}
    </section>
  );
}
