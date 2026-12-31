import { useEffect, useState } from "react";
import {
  AlertTriangle,
  Bell,
  Coffee,
  Pause,
  Play,
  RotateCcw,
  Square,
  Volume2,
  VolumeX,
} from "lucide-react";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";
import {
  FATIGUE_RESET_BREAK_MINUTES,
  FATIGUE_THRESHOLD_MINUTES,
  MAX_POMODORO_BREAK_MINUTES,
  MAX_POMODORO_FOCUS_MINUTES,
  MIN_POMODORO_BREAK_MINUTES,
  MIN_POMODORO_FOCUS_MINUTES,
  POMODORO_PRESETS,
  type FocusPreferences,
  type PomodoroCycleState,
  type PomodoroFatigueGuidance,
  type PomodoroPresetId,
  type TimerMode,
} from "./pomodoro";
import { formatTimerDisplay, type TimerState } from "./timer";

export interface PomodoroControlsPanelProps {
  preferences: FocusPreferences;
  pomodoroState: PomodoroCycleState;
  displayElapsedMs: number;
  fatigueGuidance: PomodoroFatigueGuidance;
  isSessionActive: boolean;
  onModeChange: (mode: TimerMode) => void;
  onSelectPreset: (preset: Exclude<PomodoroPresetId, "CUSTOM">) => void;
  onEnableCustomMode: () => void;
  onUpdateCustomDurations: (
    focusMinutes: number,
    breakMinutes: number,
  ) => { ok: true } | { ok: false; error: string };
  onCustomErrorChange?: (hasError: boolean) => void;
  onToggleSound: () => void;
}

export function PomodoroControlsPanel({
  preferences,
  pomodoroState,
  displayElapsedMs,
  fatigueGuidance,
  isSessionActive,
  onModeChange,
  onSelectPreset,
  onEnableCustomMode,
  onUpdateCustomDurations,
  onCustomErrorChange,
  onToggleSound,
}: PomodoroControlsPanelProps) {
  const [focusInput, setFocusInput] = useState(String(preferences.focusMinutes));
  const [breakInput, setBreakInput] = useState(String(preferences.breakMinutes));
  const [customError, setCustomError] = useState<string | null>(null);

  useEffect(() => {
    setFocusInput(String(preferences.focusMinutes));
    setBreakInput(String(preferences.breakMinutes));
    setCustomError(null);
    onCustomErrorChange?.(false);
  }, [
    preferences.focusMinutes,
    preferences.breakMinutes,
    preferences.preset,
    preferences.mode,
    onCustomErrorChange,
  ]);

  function handleCustomInputChange(nextFocusStr: string, nextBreakStr: string) {
    setFocusInput(nextFocusStr);
    setBreakInput(nextBreakStr);
    const parsedFocus = Number(nextFocusStr);
    const parsedBreak = Number(nextBreakStr);
    const result = onUpdateCustomDurations(parsedFocus, parsedBreak);
    if (!result.ok) {
      setCustomError(result.error);
      onCustomErrorChange?.(true);
    } else {
      setCustomError(null);
      onCustomErrorChange?.(false);
    }
  }

  return (
    <div className="w-full space-y-4">
      <div className="flex flex-wrap items-center justify-center gap-2">
        <div
          role="group"
          aria-label="Modo do cronômetro"
          className="inline-flex rounded-lg border border-border bg-muted/40 p-1"
        >
          <button
            type="button"
            disabled={isSessionActive}
            aria-pressed={preferences.mode === "FREE"}
            onClick={() => onModeChange("FREE")}
            className={cn(
              "rounded-md px-3 py-1.5 text-xs font-medium transition-colors disabled:opacity-60",
              preferences.mode === "FREE"
                ? "bg-background text-foreground shadow-xs"
                : "text-muted-foreground hover:text-foreground",
            )}
          >
            Modo Livre
          </button>
          <button
            type="button"
            disabled={isSessionActive}
            aria-pressed={preferences.mode === "POMODORO"}
            onClick={() => onModeChange("POMODORO")}
            className={cn(
              "rounded-md px-3 py-1.5 text-xs font-medium transition-colors disabled:opacity-60",
              preferences.mode === "POMODORO"
                ? "bg-background text-foreground shadow-xs"
                : "text-muted-foreground hover:text-foreground",
            )}
          >
            Modo Pomodoro
          </button>
        </div>

        {preferences.mode === "POMODORO" && (
          <Button
            type="button"
            size="sm"
            variant="outline"
            aria-pressed={preferences.soundEnabled}
            onClick={onToggleSound}
          >
            {preferences.soundEnabled ? (
              <>
                <Volume2 className="size-3.5" aria-hidden="true" />
                Som ligado
              </>
            ) : (
              <>
                <VolumeX className="size-3.5" aria-hidden="true" />
                Som mudo
              </>
            )}
          </Button>
        )}
      </div>

      {preferences.mode === "POMODORO" && (
        <div className="space-y-3">
          <div className="flex flex-wrap items-center justify-center gap-2">
            {(["25_5", "50_10"] as const).map((presetKey) => (
              <button
                key={presetKey}
                type="button"
                disabled={isSessionActive}
                aria-pressed={preferences.preset === presetKey}
                onClick={() => onSelectPreset(presetKey)}
                className={cn(
                  "rounded-md border px-2.5 py-1 text-xs font-medium transition-colors disabled:opacity-60",
                  preferences.preset === presetKey
                    ? "border-primary bg-primary text-primary-foreground"
                    : "border-input bg-background hover:bg-accent",
                )}
              >
                {POMODORO_PRESETS[presetKey].label}
              </button>
            ))}
            <button
              type="button"
              disabled={isSessionActive}
              aria-pressed={preferences.preset === "CUSTOM"}
              onClick={onEnableCustomMode}
              className={cn(
                "rounded-md border px-2.5 py-1 text-xs font-medium transition-colors disabled:opacity-60",
                preferences.preset === "CUSTOM"
                  ? "border-primary bg-primary text-primary-foreground"
                  : "border-input bg-background hover:bg-accent",
              )}
            >
              Personalizado
            </button>
          </div>

          {preferences.preset === "CUSTOM" && (
            <div className="mx-auto max-w-sm space-y-2 rounded-lg border border-border bg-muted/20 p-3 text-left">
              <div className="grid grid-cols-2 gap-3">
                <div className="space-y-1">
                  <label
                    htmlFor="pomodoro-focus-minutes"
                    className="block text-xs font-medium"
                  >
                    Foco (min)
                  </label>
                  <input
                    id="pomodoro-focus-minutes"
                    type="number"
                    min={MIN_POMODORO_FOCUS_MINUTES}
                    max={MAX_POMODORO_FOCUS_MINUTES}
                    step={1}
                    disabled={isSessionActive}
                    value={focusInput}
                    onChange={(e) =>
                      handleCustomInputChange(e.target.value, breakInput)
                    }
                    className="flex h-8 w-full rounded-md border border-input bg-background px-2.5 py-1 text-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50 disabled:opacity-60"
                  />
                </div>
                <div className="space-y-1">
                  <label
                    htmlFor="pomodoro-break-minutes"
                    className="block text-xs font-medium"
                  >
                    Pausa (min)
                  </label>
                  <input
                    id="pomodoro-break-minutes"
                    type="number"
                    min={MIN_POMODORO_BREAK_MINUTES}
                    max={MAX_POMODORO_BREAK_MINUTES}
                    step={1}
                    disabled={isSessionActive}
                    value={breakInput}
                    onChange={(e) =>
                      handleCustomInputChange(focusInput, e.target.value)
                    }
                    className="flex h-8 w-full rounded-md border border-input bg-background px-2.5 py-1 text-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50 disabled:opacity-60"
                  />
                </div>
              </div>
              {customError && (
                <p role="alert" className="text-xs text-destructive">
                  {customError}
                </p>
              )}
            </div>
          )}

          <div className="flex flex-wrap items-center justify-center gap-x-4 gap-y-1 text-xs text-muted-foreground">
            <span>
              Tempo líquido da sessão:{" "}
              <strong className="font-mono text-foreground">
                {formatTimerDisplay(displayElapsedMs)}
              </strong>
            </span>
            <span>
              Pomodoros concluídos:{" "}
              <strong className="text-foreground">
                {pomodoroState.completedFocusCycles}
              </strong>
            </span>
            <span>
              Foco contínuo (fadiga):{" "}
              <strong className="text-foreground">
                {fatigueGuidance.continuousMinutes} / {FATIGUE_THRESHOLD_MINUTES} min
              </strong>
            </span>
          </div>

          {pomodoroState.phase === "awaiting_break" && (
            <div
              role="status"
              className="flex items-start gap-2 rounded-lg border border-primary/40 bg-primary/10 px-3 py-2.5 text-left text-xs text-foreground"
            >
              <Bell className="mt-0.5 size-4 shrink-0 text-primary" aria-hidden="true" />
              <span>
                <strong>Etapa de foco concluída!</strong> Faça uma pausa de{" "}
                {preferences.breakMinutes} min (o tempo de pausa não entra na
                duração líquida da sessão).
              </span>
            </div>
          )}

          {pomodoroState.phase === "awaiting_focus" && (
            <div
              role="status"
              className="flex items-start gap-2 rounded-lg border border-emerald-500/40 bg-emerald-500/10 px-3 py-2.5 text-left text-xs text-foreground"
            >
              <Coffee
                className="mt-0.5 size-4 shrink-0 text-emerald-600"
                aria-hidden="true"
              />
              <span>
                <strong>Pausa concluída!</strong>{" "}
                {pomodoroState.isLongBreak
                  ? `Pausa de ${FATIGUE_RESET_BREAK_MINUTES}+ min concluída — foco contínuo do Termômetro de Fadiga reiniciado.`
                  : "Pronto para iniciar a próxima etapa de foco."}
              </span>
            </div>
          )}

          {fatigueGuidance.recommendLongBreak ? (
            <div
              role="status"
              aria-label="Orientação de pausa e fadiga"
              className="flex items-start gap-2 rounded-lg border border-amber-500/40 bg-amber-500/10 px-3 py-2 text-left text-xs text-foreground"
            >
              <AlertTriangle
                className="mt-0.5 size-4 shrink-0 text-amber-600"
                aria-hidden="true"
              />
              <span>
                {fatigueGuidance.reachedFatigueThreshold ? (
                  <>
                    Você atingiu <strong>{FATIGUE_THRESHOLD_MINUTES} min</strong>{" "}
                    de foco contínuo sem pausa de {FATIGUE_RESET_BREAK_MINUTES}{" "}
                    min. Pelo <strong>Termômetro de Fadiga</strong>, faça uma
                    pausa longa de{" "}
                    <strong>{FATIGUE_RESET_BREAK_MINUTES} min</strong> para
                    reiniciar a contagem contínua.
                  </>
                ) : (
                  <>
                    Etapa configurada com{" "}
                    <strong>{preferences.focusMinutes} min</strong> (acima de{" "}
                    {FATIGUE_THRESHOLD_MINUTES} min). Pelo{" "}
                    <strong>Termômetro de Fadiga</strong>, faça uma pausa longa
                    de pelo menos{" "}
                    <strong>{FATIGUE_RESET_BREAK_MINUTES} min</strong> ao
                    concluir.
                  </>
                )}
              </span>
            </div>
          ) : fatigueGuidance.shortBreakKeepsContinuousFocus ? (
            <p className="text-xs text-muted-foreground">
              Pausas abaixo de {FATIGUE_RESET_BREAK_MINUTES} min descansam entre
              etapas mantendo o foco contínuo do Termômetro de Fadiga; após
              acumular {FATIGUE_THRESHOLD_MINUTES} min, faça uma pausa de{" "}
              {FATIGUE_RESET_BREAK_MINUTES} min.
            </p>
          ) : (
            <p className="text-xs text-muted-foreground">
              Pausa configurada (≥ {FATIGUE_RESET_BREAK_MINUTES} min) reinicia o
              foco contínuo de {FATIGUE_THRESHOLD_MINUTES} min do Termômetro de
              Fadiga.
            </p>
          )}
        </div>
      )}
    </div>
  );
}

export interface PomodoroActionControlsProps {
  timerState: TimerState;
  pomodoroState: PomodoroCycleState;
  preferences: FocusPreferences;
  fatigueGuidance: PomodoroFatigueGuidance;
  canStart: boolean;
  onStart: () => void;
  onPause: () => void;
  onResume: () => void;
  onDiscard: () => void;
  onFinish: () => void;
  onStartBreak: (customBreakMinutes?: number) => void;
  onToggleBreakPause: () => void;
  onSkipBreak: () => void;
}

export function PomodoroActionControls({
  timerState,
  pomodoroState,
  preferences,
  fatigueGuidance,
  canStart,
  onStart,
  onPause,
  onResume,
  onDiscard,
  onFinish,
  onStartBreak,
  onToggleBreakPause,
  onSkipBreak,
}: PomodoroActionControlsProps) {
  const longBreakButton = fatigueGuidance.reachedFatigueThreshold ? (
    <Button
      type="button"
      size="lg"
      variant="outline"
      onClick={() => onStartBreak(FATIGUE_RESET_BREAK_MINUTES)}
    >
      <Coffee className="size-4" aria-hidden="true" />
      Iniciar pausa longa ({FATIGUE_RESET_BREAK_MINUTES} min)
    </Button>
  ) : null;

  switch (pomodoroState.phase) {
    case "idle":
      return (
        <Button type="button" size="lg" disabled={!canStart} onClick={onStart}>
          <Play className="size-4" aria-hidden="true" />
          Iniciar
        </Button>
      );

    case "focus":
      if (timerState.status === "running") {
        return (
          <>
            <Button type="button" size="lg" variant="secondary" onClick={onPause}>
              <Pause className="size-4" aria-hidden="true" />
              Pausar
            </Button>
            {longBreakButton}
            <Button type="button" size="lg" onClick={onFinish}>
              <Square className="size-4" aria-hidden="true" />
              Finalizar
            </Button>
          </>
        );
      }
      return (
        <>
          <Button type="button" size="lg" variant="secondary" onClick={onResume}>
            <Play className="size-4" aria-hidden="true" />
            Retomar
          </Button>
          {longBreakButton}
          <Button type="button" size="lg" onClick={onFinish}>
            <Square className="size-4" aria-hidden="true" />
            Finalizar
          </Button>
          <Button type="button" size="lg" variant="ghost" onClick={onDiscard}>
            <RotateCcw className="size-4" aria-hidden="true" />
            Descartar
          </Button>
        </>
      );

    case "awaiting_break":
      return (
        <>
          <Button
            type="button"
            size="lg"
            variant={fatigueGuidance.recommendLongBreak ? "secondary" : "default"}
            onClick={() => onStartBreak()}
          >
            <Coffee className="size-4" aria-hidden="true" />
            Iniciar pausa ({preferences.breakMinutes} min)
          </Button>
          {preferences.breakMinutes < FATIGUE_RESET_BREAK_MINUTES && (
            <Button
              type="button"
              size="lg"
              variant={fatigueGuidance.recommendLongBreak ? "default" : "outline"}
              onClick={() => onStartBreak(FATIGUE_RESET_BREAK_MINUTES)}
            >
              <Coffee className="size-4" aria-hidden="true" />
              Iniciar pausa longa ({FATIGUE_RESET_BREAK_MINUTES} min)
            </Button>
          )}
          <Button
            type="button"
            size="lg"
            variant="secondary"
            disabled={!canStart}
            onClick={onStart}
          >
            <Play className="size-4" aria-hidden="true" />
            Próximo foco
          </Button>
          <Button type="button" size="lg" variant="outline" onClick={onFinish}>
            <Square className="size-4" aria-hidden="true" />
            Finalizar
          </Button>
          <Button type="button" size="lg" variant="ghost" onClick={onDiscard}>
            <RotateCcw className="size-4" aria-hidden="true" />
            Descartar
          </Button>
        </>
      );

    case "break":
      return (
        <>
          <Button
            type="button"
            size="lg"
            variant="secondary"
            onClick={onToggleBreakPause}
          >
            {pomodoroState.breakPaused ? (
              <>
                <Play className="size-4" aria-hidden="true" />
                Retomar pausa
              </>
            ) : (
              <>
                <Pause className="size-4" aria-hidden="true" />
                Pausar pausa
              </>
            )}
          </Button>
          <Button type="button" size="lg" variant="outline" onClick={onSkipBreak}>
            Encerrar pausa
          </Button>
          <Button type="button" size="lg" onClick={onFinish}>
            <Square className="size-4" aria-hidden="true" />
            Finalizar
          </Button>
          <Button type="button" size="lg" variant="ghost" onClick={onDiscard}>
            <RotateCcw className="size-4" aria-hidden="true" />
            Descartar
          </Button>
        </>
      );

    case "awaiting_focus":
      return (
        <>
          <Button type="button" size="lg" disabled={!canStart} onClick={onStart}>
            <Play className="size-4" aria-hidden="true" />
            Iniciar próximo foco
          </Button>
          <Button type="button" size="lg" variant="outline" onClick={onFinish}>
            <Square className="size-4" aria-hidden="true" />
            Finalizar
          </Button>
          <Button type="button" size="lg" variant="ghost" onClick={onDiscard}>
            <RotateCcw className="size-4" aria-hidden="true" />
            Descartar
          </Button>
        </>
      );
  }
}
