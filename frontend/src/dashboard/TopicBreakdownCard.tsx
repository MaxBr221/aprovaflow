import { Target } from "lucide-react";
import { useState, type ReactNode } from "react";
import { cn } from "@/lib/utils";
import type {
  SubjectStudyDistribution,
  TopicStudyDistribution,
} from "@/dashboard/types";
import { formatOneDecimalPtBr } from "@/study/fatigue";

function formatHoursMinutes(totalMinutes: number): string {
  const safeMinutes = Math.max(0, Math.round(totalMinutes));
  const hours = Math.floor(safeMinutes / 60);
  const mins = safeMinutes % 60;
  if (hours === 0) {
    return `${mins}m`;
  }
  return mins === 0 ? `${hours}h` : `${hours}h ${mins}m`;
}

function resolveParetoBadge(topic: TopicStudyDistribution): {
  label: "Prioridade alta" | "Em evolução" | "Dominado" | "Sem questões";
  className: string;
} {
  if (topic.questionsAttempted === 0 || topic.accuracyRate === null) {
    if (topic.totalMinutes >= 90) {
      return {
        label: "Prioridade alta",
        className: "border-destructive/40 bg-destructive/10 text-destructive",
      };
    }
    return {
      label: "Sem questões",
      className: "border-border bg-muted text-muted-foreground",
    };
  }
  if (topic.accuracyRate < 70) {
    return {
      label: "Prioridade alta",
      className: "border-destructive/40 bg-destructive/10 text-destructive",
    };
  }
  if (topic.accuracyRate < 85) {
    return {
      label: "Em evolução",
      className:
        "border-amber-500/40 bg-amber-500/10 text-amber-800 dark:text-amber-300",
    };
  }
  return {
    label: "Dominado",
    className:
      "border-emerald-500/40 bg-emerald-500/10 text-emerald-700 dark:text-emerald-300",
  };
}

interface TopicBreakdownCardProps {
  topics: TopicStudyDistribution[];
  subjects: SubjectStudyDistribution[];
  headerExtra?: ReactNode;
}

export function TopicBreakdownCard({
  topics,
  subjects,
  headerExtra,
}: TopicBreakdownCardProps) {
  const [selectedSubjectId, setSelectedSubjectId] = useState("");

  const subjectOptions = (() => {
    const map = new Map<string, string>();
    for (const s of subjects) {
      map.set(s.subjectId, s.subjectName);
    }
    for (const t of topics) {
      if (!map.has(t.subjectId)) {
        map.set(t.subjectId, t.subjectName);
      }
    }
    return Array.from(map.entries()).map(([id, name]) => ({ id, name }));
  })();

  const filteredTopics = selectedSubjectId
    ? topics.filter((topic) => topic.subjectId === selectedSubjectId)
    : topics;

  const sortedTopics = [...filteredTopics].sort((a, b) => {
    const aHigh = resolveParetoBadge(a).label === "Prioridade alta" ? 1 : 0;
    const bHigh = resolveParetoBadge(b).label === "Prioridade alta" ? 1 : 0;
    if (aHigh !== bHigh) {
      return bHigh - aHigh;
    }
    return b.totalDurationSeconds - a.totalDurationSeconds;
  });

  const highPriorityCount = filteredTopics.filter(
    (topic) => resolveParetoBadge(topic).label === "Prioridade alta",
  ).length;

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="space-y-1">
          <div className="flex items-center gap-2">
            <Target className="size-5 text-primary" aria-hidden="true" />
            <h2 className="text-lg font-semibold tracking-tight">
              Detalhamento por tópicos e Matriz Pareto
            </h2>
          </div>
          <p className="text-xs text-muted-foreground">
            Identifique onde você investe mais horas e quais tópicos exigem reforço imediato.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          {headerExtra}
          <select
            aria-label="Filtrar por matéria"
            value={selectedSubjectId}
            onChange={(event) => setSelectedSubjectId(event.target.value)}
            className="h-8 rounded-md border border-input bg-background px-2.5 text-xs font-medium text-foreground shadow-xs focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
          >
            <option value="">Todas as matérias</option>
            {subjectOptions.map((subject) => (
              <option key={subject.id} value={subject.id}>
                {subject.name}
              </option>
            ))}
          </select>
        </div>
      </div>

      {filteredTopics.length > 0 && (
        <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-border/80 bg-muted/20 px-3 py-2 text-xs text-muted-foreground">
          <span>
            Matriz Pareto: destaque automático para tópicos com acerto abaixo de 70% ou alto volume sem questões.
          </span>
          <span className="font-semibold text-foreground">
            {highPriorityCount} em reforço · {filteredTopics.length} tópicos
          </span>
        </div>
      )}

      {sortedTopics.length === 0 ? (
        <p className="rounded-lg border border-dashed border-border p-6 text-center text-sm text-muted-foreground">
          Nenhum tópico estudado para o filtro selecionado neste período.
        </p>
      ) : (
        <ul className="space-y-2.5">
          {sortedTopics.map((topic) => {
            const pareto = resolveParetoBadge(topic);
            const barWidth = Math.min(100, Math.max(0, topic.percentage));
            return (
              <li
                key={topic.topicId}
                className="space-y-2 rounded-lg border border-border/70 p-3"
              >
                <div className="flex flex-wrap items-center justify-between gap-2 text-sm">
                  <div className="flex min-w-0 flex-wrap items-center gap-2">
                    <span className="truncate font-semibold text-foreground">
                      {topic.topicName}
                    </span>
                    <span className="text-xs text-muted-foreground">
                      · {topic.subjectName}
                    </span>
                    <span
                      className={cn(
                        "rounded border px-2 py-0.5 text-[11px] font-medium",
                        pareto.className,
                      )}
                    >
                      {pareto.label}
                    </span>
                  </div>
                  <span className="shrink-0 font-semibold text-foreground">
                    {formatHoursMinutes(topic.totalMinutes)} ({formatOneDecimalPtBr(topic.percentage)}%)
                  </span>
                </div>

                <div className="h-1.5 w-full overflow-hidden rounded-full bg-secondary">
                  <div
                    className="h-full bg-primary transition-all"
                    style={{ width: `${barWidth}%` }}
                  />
                </div>

                <div className="flex flex-wrap items-center justify-between gap-2 text-xs text-muted-foreground">
                  <span>
                    {topic.sessionCount}{" "}
                    {topic.sessionCount === 1 ? "sessão" : "sessões"}
                  </span>
                  <span>
                    {topic.accuracyRate !== null
                      ? `${formatOneDecimalPtBr(topic.accuracyRate)}% de acerto (${topic.questionsCorrect}/${topic.questionsAttempted})`
                      : "Sem questões"}
                  </span>
                </div>
              </li>
            );
          })}
        </ul>
      )}
    </div>
  );
}
