import { Sparkles } from "lucide-react";
import type { CriticalTopicSummary } from "@/ai/types";

interface CriticalTopicChecklistCardProps {
  summary: CriticalTopicSummary;
}

export function CriticalTopicChecklistCard({ summary }: CriticalTopicChecklistCardProps) {
  return (
    <div className="rounded-lg border border-primary/20 bg-primary/5 p-3.5 space-y-2.5 text-sm">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <span className="inline-flex items-center gap-1.5 text-xs font-semibold uppercase tracking-wide text-primary">
          <Sparkles className="size-3.5" aria-hidden="true" />
          Checklist rápido com IA
        </span>
        <span className="rounded-full border border-border bg-background px-2 py-0.5 text-xs text-muted-foreground">
          {summary.modelName}
        </span>
      </div>

      <p className="text-foreground">{summary.diagnosis}</p>

      {summary.reviewChecklist.length > 0 && (
        <div className="space-y-1">
          <p className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">
            Roteiro de revisão
          </p>
          <ul className="list-disc space-y-1 pl-5 text-foreground">
            {summary.reviewChecklist.map((step, index) => (
              <li key={`${step}-${index}`}>{step}</li>
            ))}
          </ul>
        </div>
      )}

      {summary.memoryTraps.length > 0 && (
        <div className="space-y-1">
          <p className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">
            Pegadinhas e atenção
          </p>
          <ul className="list-disc space-y-1 pl-5 text-muted-foreground">
            {summary.memoryTraps.map((trap, index) => (
              <li key={`${trap}-${index}`}>{trap}</li>
            ))}
          </ul>
        </div>
      )}

      <p className="text-xs text-muted-foreground">
        <strong className="text-foreground">Foco prático:</strong> {summary.practiceFocus}
      </p>
    </div>
  );
}
