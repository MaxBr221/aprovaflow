import { Download, Flame, Share2, X } from "lucide-react";
import { useEffect } from "react";
import { Button } from "@/components/ui/button";
import type { AnalyticsResponse } from "@/dashboard/types";
import { formatOneDecimalPtBr } from "@/study/fatigue";

interface WeeklyShareCardModalProps {
  open: boolean;
  analytics: AnalyticsResponse;
  streakDays: number;
  onClose: () => void;
}

export function WeeklyShareCardModal({
  open,
  analytics,
  streakDays,
  onClose,
}: WeeklyShareCardModalProps) {
  useEffect(() => {
    if (!open) {
      return;
    }
    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape") {
        onClose();
      }
    }
    window.addEventListener("keydown", handleKeyDown);
    return () => window.removeEventListener("keydown", handleKeyDown);
  }, [open, onClose]);

  if (!open) {
    return null;
  }

  const topSubject = [...(analytics.hoursBySubject ?? [])].sort(
    (a, b) => b.totalDurationSeconds - a.totalDurationSeconds,
  )[0];
  const formattedHours = `${formatOneDecimalPtBr(analytics.totalHours)} h`;
  const streakLabel = `${streakDays} ${
    streakDays === 1 ? "dia seguido" : "dias seguidos"
  }`;
  const computedAccuracy =
    analytics.totalQuestionsAttempted > 0
      ? (analytics.totalQuestionsCorrect * 100) / analytics.totalQuestionsAttempted
      : null;
  const accuracyLabel =
    computedAccuracy === null
      ? "—"
      : `${formatOneDecimalPtBr(computedAccuracy)}%`;

  function handleDownloadPng() {
    const canvas = document.createElement("canvas");
    canvas.width = 1200;
    canvas.height = 630;
    const ctx = canvas.getContext("2d");
    if (!ctx) {
      return;
    }

    const gradient = ctx.createLinearGradient(0, 0, 1200, 630);
    gradient.addColorStop(0, "#0F172A");
    gradient.addColorStop(1, "#064E3B");
    ctx.fillStyle = gradient;
    ctx.fillRect(0, 0, 1200, 630);

    ctx.fillStyle = "#34D399";
    ctx.font = "bold 28px sans-serif";
    ctx.fillText("APROVAFLOW · RESUMO DE ESTUDOS", 72, 92);

    ctx.fillStyle = "#F8FAFC";
    ctx.font = "bold 88px sans-serif";
    ctx.fillText(formattedHours, 72, 240);

    ctx.fillStyle = "#CBD5E1";
    ctx.font = "26px sans-serif";
    ctx.fillText(
      `Sequência: ${streakLabel}  |  Questões: ${analytics.totalQuestionsAttempted} (${accuracyLabel})`,
      72,
      320,
    );

    if (topSubject) {
      ctx.fillStyle = "#E2E8F0";
      ctx.font = "26px sans-serif";
      ctx.fillText(`Matéria foco: ${topSubject.subjectName}`, 72, 390);
    }

    ctx.fillStyle = "#94A3B8";
    ctx.font = "22px sans-serif";
    ctx.fillText(
      `Período: ${analytics.startDate} a ${analytics.endDate}`,
      72,
      540,
    );

    const dataUrl = canvas.toDataURL("image/png");
    const link = document.createElement("a");
    link.href = dataUrl;
    link.setAttribute("download", `aprovaflow-resumo-${analytics.endDate}.png`);
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
  }

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4 backdrop-blur-xs"
      onClick={(event) => {
        if (event.target === event.currentTarget) {
          onClose();
        }
      }}
    >
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby="share-summary-dialog-title"
        className="w-full max-w-lg space-y-5 rounded-2xl border border-border bg-card p-6 text-card-foreground shadow-xl"
      >
        <div className="flex items-start justify-between gap-3">
          <div className="space-y-1">
            <div className="flex items-center gap-2">
              <Share2 className="size-5 text-primary" aria-hidden="true" />
              <h2
                id="share-summary-dialog-title"
                className="text-lg font-semibold tracking-tight"
              >
                Compartilhar resumo da semana
              </h2>
            </div>
            <p className="text-xs text-muted-foreground">
              Baixe um card pronto para postar no Instagram, WhatsApp ou grupo de estudos.
            </p>
          </div>
          <Button
            type="button"
            variant="ghost"
            size="sm"
            aria-label="Fechar"
            onClick={onClose}
          >
            <X className="size-4" aria-hidden="true" />
          </Button>
        </div>

        <div className="space-y-4 rounded-xl bg-gradient-to-br from-slate-900 via-slate-900 to-emerald-950 p-6 text-white shadow-inner">
          <div className="flex items-center justify-between text-xs font-semibold tracking-wider text-emerald-300 uppercase">
            <span>AprovaFlow</span>
            <span>
              {analytics.startDate} · {analytics.endDate}
            </span>
          </div>

          <div className="grid grid-cols-2 gap-4 pt-1">
            <div>
              <p className="text-xs text-slate-300">Horas líquidas</p>
              <p className="text-3xl font-bold tracking-tight">{formattedHours}</p>
            </div>
            <div>
              <p className="text-xs text-slate-300">Ofensiva atual</p>
              <p className="inline-flex items-center gap-1.5 text-xl font-bold">
                <Flame className="size-5 text-amber-400" aria-hidden="true" />
                {streakLabel}
              </p>
            </div>
          </div>

          <div className="grid grid-cols-2 gap-4 border-t border-white/10 pt-3 text-xs">
            <div>
              <p className="text-slate-300">Questões e acerto</p>
              <p className="font-semibold text-white">
                {analytics.totalQuestionsAttempted} questões ({accuracyLabel})
              </p>
            </div>
            <div>
              <p className="text-slate-300">Matéria mais estudada</p>
              <p className="truncate font-semibold text-white">
                {topSubject ? topSubject.subjectName : "—"}
              </p>
            </div>
          </div>
        </div>

        <div className="flex flex-wrap justify-end gap-2">
          <Button type="button" variant="outline" onClick={onClose}>
            Fechar resumo
          </Button>
          <Button type="button" onClick={handleDownloadPng}>
            <Download className="size-4" aria-hidden="true" />
            Baixar PNG
          </Button>
        </div>
      </div>
    </div>
  );
}
