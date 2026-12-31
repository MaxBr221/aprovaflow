import { CalendarDays, ChevronLeft, ChevronRight, Lock, Play } from "lucide-react";
import { useEffect, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import { Button } from "@/components/ui/button";
import { extractSessionDateKey } from "@/dashboard/exportCsv";
import { cn } from "@/lib/utils";
import { formatOneDecimalPtBr } from "@/study/fatigue";
import { listStudySessions } from "@/study/sessionsApi";
import type { StudySession, StudyType } from "@/study/types";

const MONTH_NAMES_PT = [
  "Janeiro",
  "Fevereiro",
  "Março",
  "Abril",
  "Maio",
  "Junho",
  "Julho",
  "Agosto",
  "Setembro",
  "Outubro",
  "Novembro",
  "Dezembro",
];

const WEEKDAY_HEADERS = ["Dom", "Seg", "Ter", "Qua", "Qui", "Sex", "Sáb"];

const STUDY_TYPE_LABEL: Record<StudyType, string> = {
  THEORY: "Teoria",
  REVIEW: "Revisão",
  QUESTIONS: "Questões",
  LAW: "Lei Seca",
};

function parseYearMonth(isoDate: string): { year: number; month: number } {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(isoDate);
  if (match) {
    return { year: Number(match[1]), month: Number(match[2]) - 1 };
  }
  const now = new Date();
  return { year: now.getFullYear(), month: now.getMonth() };
}

function addDaysIso(isoDate: string, deltaDays: number): string {
  const parsed = new Date(`${isoDate}T12:00:00Z`);
  if (Number.isNaN(parsed.getTime())) {
    return isoDate;
  }
  parsed.setUTCDate(parsed.getUTCDate() + deltaDays);
  return parsed.toISOString().slice(0, 10);
}

function formatHoursMinutes(totalMinutes: number): string {
  const safe = Math.max(0, Math.round(totalMinutes));
  const hours = Math.floor(safe / 60);
  const mins = safe % 60;
  if (hours === 0) {
    return `${mins}m`;
  }
  return mins === 0 ? `${hours}h` : `${hours}h ${mins}m`;
}

interface StudyCalendarCardProps {
  endDate: string;
  isPro: boolean;
  onRequirePro: () => void;
}

export function StudyCalendarCard({
  endDate,
  isPro,
  onRequirePro,
}: StudyCalendarCardProps) {
  const initialYm = parseYearMonth(endDate);
  const [viewYear, setViewYear] = useState(initialYm.year);
  const [viewMonth, setViewMonth] = useState(initialYm.month);
  const [sessions, setSessions] = useState<StudySession[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [selectedDateKey, setSelectedDateKey] = useState<string | null>(null);

  useEffect(() => {
    const controller = new AbortController();
    setIsLoading(true);
    setLoadError(null);

    listStudySessions(controller.signal)
      .then((rows) => {
        if (!controller.signal.aborted) {
          setSessions(rows);
        }
      })
      .catch((error) => {
        if (!controller.signal.aborted) {
          setLoadError(
            error instanceof Error
              ? error.message
              : "Não foi possível carregar o calendário de sessões.",
          );
        }
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          setIsLoading(false);
        }
      });

    return () => {
      controller.abort();
    };
  }, []);

  const freeFloorDate = useMemo(() => addDaysIso(endDate, -6), [endDate]);

  const sessionsByDate = useMemo(() => {
    const grouped = new Map<string, StudySession[]>();
    for (const session of sessions) {
      const dateKey = extractSessionDateKey(session.finishedAt || session.startedAt);
      const list = grouped.get(dateKey);
      if (list) {
        list.push(session);
      } else {
        grouped.set(dateKey, [session]);
      }
    }
    return grouped;
  }, [sessions]);

  const firstWeekday = new Date(viewYear, viewMonth, 1).getDay();
  const daysInMonth = new Date(viewYear, viewMonth + 1, 0).getDate();

  function handlePrevMonth() {
    const prevMonthEndDate = new Date(viewYear, viewMonth, 0).toISOString().slice(0, 10);
    if (!isPro && prevMonthEndDate < freeFloorDate) {
      onRequirePro();
      return;
    }
    if (viewMonth === 0) {
      setViewYear((y) => y - 1);
      setViewMonth(11);
    } else {
      setViewMonth((m) => m - 1);
    }
    setSelectedDateKey(null);
  }

  function handleNextMonth() {
    if (viewMonth === 11) {
      setViewYear((y) => y + 1);
      setViewMonth(0);
    } else {
      setViewMonth((m) => m + 1);
    }
    setSelectedDateKey(null);
  }

  const selectedDaySessions = selectedDateKey
    ? sessionsByDate.get(selectedDateKey) ?? []
    : [];

  return (
    <section
      aria-label="Calendário mensal de estudos"
      className="space-y-4 rounded-xl border border-border p-6"
    >
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="space-y-1">
          <div className="flex items-center gap-2">
            <CalendarDays className="size-5 text-primary" aria-hidden="true" />
            <h2 className="text-lg font-semibold tracking-tight">
              Calendário mensal de estudos
            </h2>
          </div>
          <p className="text-xs text-muted-foreground">
            Clique em um dia estudado para ver as matérias, tópicos e acertos registrados.
          </p>
        </div>

        <div className="flex items-center gap-2">
          <Button
            type="button"
            variant="outline"
            size="sm"
            aria-label="Mês anterior"
            onClick={handlePrevMonth}
          >
            <ChevronLeft className="size-4" aria-hidden="true" />
          </Button>
          <span className="min-w-[140px] text-center text-sm font-semibold">
            {MONTH_NAMES_PT[viewMonth]} {viewYear}
          </span>
          <Button
            type="button"
            variant="outline"
            size="sm"
            aria-label="Próximo mês"
            onClick={handleNextMonth}
          >
            <ChevronRight className="size-4" aria-hidden="true" />
          </Button>
        </div>
      </div>

      {!isPro && (
        <div className="flex items-center gap-2 rounded-lg border border-amber-500/30 bg-amber-500/10 px-3 py-2 text-xs text-amber-900 dark:text-amber-200">
          <Lock className="size-3.5 shrink-0" aria-hidden="true" />
          <span>
            No plano Free você navega pelos últimos 7 dias ({freeFloorDate.slice(8, 10)}/
            {freeFloorDate.slice(5, 7)} a {endDate.slice(8, 10)}/{endDate.slice(5, 7)}). O histórico completo mensal é do Pro.
          </span>
        </div>
      )}

      {isLoading ? (
        <p className="py-8 text-center text-sm text-muted-foreground">
          Carregando registros do calendário...
        </p>
      ) : loadError ? (
        <p role="alert" className="text-sm text-destructive">
          {loadError}
        </p>
      ) : (
        <div className="space-y-4">
          <div className="grid grid-cols-7 gap-1.5 text-center text-xs font-medium text-muted-foreground">
            {WEEKDAY_HEADERS.map((weekday) => (
              <div key={weekday} className="py-1">
                {weekday}
              </div>
            ))}
          </div>

          <div className="grid grid-cols-7 gap-1.5">
            {Array.from({ length: firstWeekday }).map((_, index) => (
              <div key={`empty-${index}`} className="h-16 rounded-lg bg-muted/20" />
            ))}

            {Array.from({ length: daysInMonth }).map((_, idx) => {
              const dayNumber = idx + 1;
              const monthStr = String(viewMonth + 1).padStart(2, "0");
              const dayStr = String(dayNumber).padStart(2, "0");
              const dateKey = `${viewYear}-${monthStr}-${dayStr}`;
              const daySessions = sessionsByDate.get(dateKey) ?? [];
              const totalMinutes = daySessions.reduce(
                (sum, item) => sum + Math.round(item.durationSeconds / 60),
                0,
              );
              const isLockedByFree = !isPro && dateKey < freeFloorDate;
              const isSelected = selectedDateKey === dateKey;
              const formattedTotal =
                totalMinutes > 0 ? formatHoursMinutes(totalMinutes) : "sem registros";

              return (
                <button
                  key={dateKey}
                  type="button"
                  disabled={isLockedByFree}
                  aria-pressed={isSelected}
                  aria-label={`${dayStr}/${monthStr} — ${formattedTotal}${
                    daySessions.length > 0
                      ? ` (${daySessions.length} ${daySessions.length === 1 ? "sessão" : "sessões"})`
                      : ""
                  }`}
                  onClick={() => setSelectedDateKey(dateKey)}
                  className={cn(
                    "flex h-16 flex-col items-start justify-between rounded-lg border p-2 text-left text-xs transition-colors",
                    totalMinutes > 0
                      ? "border-emerald-500/40 bg-emerald-500/10 hover:bg-emerald-500/15"
                      : "border-border/70 bg-background hover:bg-accent/50",
                    isSelected && "ring-2 ring-primary",
                    isLockedByFree && "cursor-not-allowed opacity-45 hover:bg-background",
                  )}
                >
                  <span className="font-semibold text-foreground">{dayNumber}</span>
                  {totalMinutes > 0 ? (
                    <span className="rounded bg-emerald-600 px-1.5 py-0.5 text-[11px] font-medium text-white dark:bg-emerald-500">
                      {formattedTotal}
                    </span>
                  ) : (
                    <span className="text-[10px] text-muted-foreground">—</span>
                  )}
                </button>
              );
            })}
          </div>

          {selectedDateKey ? (
            <div className="space-y-2 rounded-lg border border-border bg-muted/20 p-4">
              <div className="flex items-center justify-between gap-2">
                <h3 className="text-sm font-semibold">
                  Sessões em {selectedDateKey.slice(8, 10)}/{selectedDateKey.slice(5, 7)}/
                  {selectedDateKey.slice(0, 4)}
                </h3>
                <span className="text-xs text-muted-foreground">
                  {selectedDaySessions.length}{" "}
                  {selectedDaySessions.length === 1 ? "registro" : "registros"}
                </span>
              </div>

              {selectedDaySessions.length === 0 ? (
                <div className="flex flex-wrap items-center justify-between gap-2 text-xs text-muted-foreground">
                  <span>Nenhuma sessão registrada neste dia.</span>
                  <Button asChild size="sm" variant="outline">
                    <Link to="/foco">
                      <Play className="size-3.5" aria-hidden="true" />
                      Registrar estudo
                    </Link>
                  </Button>
                </div>
              ) : (
                <ul className="space-y-2">
                  {selectedDaySessions.map((session) => {
                    const accuracy =
                      session.questionsAttempted > 0
                        ? (session.questionsCorrect * 100) / session.questionsAttempted
                        : null;
                    return (
                      <li
                        key={session.id}
                        className="flex flex-wrap items-center justify-between gap-2 rounded-md border border-border bg-background px-3 py-2 text-xs"
                      >
                        <div className="min-w-0 space-y-0.5">
                          <div className="flex flex-wrap items-center gap-2">
                            {session.subjectColorHex && (
                              <span
                                className="size-2 shrink-0 rounded-full"
                                style={{ backgroundColor: session.subjectColorHex }}
                                aria-hidden="true"
                              />
                            )}
                            <span className="font-semibold text-foreground">
                              {session.topicName ?? "Tópico estudado"}
                            </span>
                            {session.subjectName && (
                              <span className="text-muted-foreground">
                                · {session.subjectName}
                              </span>
                            )}
                            <span className="rounded border border-border px-1.5 py-0.5 text-[10px] text-muted-foreground">
                              {STUDY_TYPE_LABEL[session.studyType] ?? session.studyType}
                            </span>
                          </div>
                        </div>

                        <div className="flex items-center gap-3 text-muted-foreground">
                          <span className="font-medium text-foreground">
                            {formatHoursMinutes(Math.round(session.durationSeconds / 60))}
                          </span>
                          <span>
                            {accuracy !== null
                              ? `${formatOneDecimalPtBr(accuracy)}% (${session.questionsCorrect}/${session.questionsAttempted})`
                              : "Sem questões"}
                          </span>
                        </div>
                      </li>
                    );
                  })}
                </ul>
              )}
            </div>
          ) : (
            <p className="text-xs text-muted-foreground">
              Selecione qualquer dia do calendário para ver os detalhes do estudo.
            </p>
          )}
        </div>
      )}
    </section>
  );
}
