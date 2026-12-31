import {
  computeElapsedMs,
  DEFAULT_DOCUMENT_TITLE,
  formatTimerDocumentTitle,
  pauseTimer,
  startTimer,
  type TimerState,
} from "./timer";

export const FATIGUE_THRESHOLD_MINUTES = 60;
export const FATIGUE_RESET_BREAK_MINUTES = 15;
export const MIN_POMODORO_FOCUS_MINUTES = 1;
export const MAX_POMODORO_FOCUS_MINUTES = 120;
export const MIN_POMODORO_BREAK_MINUTES = 1;
export const MAX_POMODORO_BREAK_MINUTES = 30;

const FATIGUE_RESET_BREAK_MS = FATIGUE_RESET_BREAK_MINUTES * 60_000;

export type TimerMode = "FREE" | "POMODORO";
export type PomodoroPresetId = "25_5" | "50_10" | "CUSTOM";
export type PomodoroPhase =
  | "idle"
  | "focus"
  | "awaiting_break"
  | "break"
  | "awaiting_focus";
export type PomodoroCycleEvent = "focus_completed" | "break_completed";

export const POMODORO_PRESETS: Record<
  Exclude<PomodoroPresetId, "CUSTOM">,
  { focusMinutes: number; breakMinutes: number; label: string }
> = {
  "25_5": { focusMinutes: 25, breakMinutes: 5, label: "25/5 min" },
  "50_10": { focusMinutes: 50, breakMinutes: 10, label: "50/10 min" },
};

export interface FocusPreferences {
  mode: TimerMode;
  preset: PomodoroPresetId;
  focusMinutes: number;
  breakMinutes: number;
  soundEnabled: boolean;
}

export interface PomodoroCycleState {
  phase: PomodoroPhase;
  completedFocusCycles: number;
  focusCycleBaseElapsedMs: number;
  continuousFocusResetElapsedMs: number;
  breakDurationMs: number;
  breakAccumulatedMs: number;
  breakSegmentStartMs: number | null;
  breakPaused: boolean;
  isLongBreak: boolean;
}

export interface PomodoroSyncResult {
  timerState: TimerState;
  pomodoro: PomodoroCycleState;
  elapsedFocusMs: number;
  remainingPhaseMs: number;
  transitionedEvent: PomodoroCycleEvent | null;
}

export interface PomodoroFatigueGuidance {
  continuousMinutes: number;
  reachedFatigueThreshold: boolean;
  configuredExceedsThreshold: boolean;
  shortBreakKeepsContinuousFocus: boolean;
  recommendLongBreak: boolean;
}

export function isLongBreakDurationMs(durationMs: number): boolean {
  return durationMs >= FATIGUE_RESET_BREAK_MS;
}

export function createDefaultFocusPreferences(): FocusPreferences {
  return {
    mode: "FREE",
    preset: "25_5",
    focusMinutes: POMODORO_PRESETS["25_5"].focusMinutes,
    breakMinutes: POMODORO_PRESETS["25_5"].breakMinutes,
    soundEnabled: true,
  };
}

export function applyPomodoroPreset(
  prefs: FocusPreferences,
  preset: Exclude<PomodoroPresetId, "CUSTOM">,
): FocusPreferences {
  const target = POMODORO_PRESETS[preset];
  return {
    ...prefs,
    preset,
    focusMinutes: target.focusMinutes,
    breakMinutes: target.breakMinutes,
  };
}

export function validatePomodoroDurations(
  focusMinutes: number,
  breakMinutes: number,
):
  | { ok: true; focusMinutes: number; breakMinutes: number }
  | { ok: false; error: string } {
  if (
    !Number.isInteger(focusMinutes) ||
    focusMinutes < MIN_POMODORO_FOCUS_MINUTES ||
    focusMinutes > MAX_POMODORO_FOCUS_MINUTES
  ) {
    return {
      ok: false,
      error: `Informe um foco inteiro entre ${MIN_POMODORO_FOCUS_MINUTES} e ${MAX_POMODORO_FOCUS_MINUTES} minutos.`,
    };
  }
  if (
    !Number.isInteger(breakMinutes) ||
    breakMinutes < MIN_POMODORO_BREAK_MINUTES ||
    breakMinutes > MAX_POMODORO_BREAK_MINUTES
  ) {
    return {
      ok: false,
      error: `Informe uma pausa inteira entre ${MIN_POMODORO_BREAK_MINUTES} e ${MAX_POMODORO_BREAK_MINUTES} minutos.`,
    };
  }
  return { ok: true, focusMinutes, breakMinutes };
}

export function createIdlePomodoroState(): PomodoroCycleState {
  return {
    phase: "idle",
    completedFocusCycles: 0,
    focusCycleBaseElapsedMs: 0,
    continuousFocusResetElapsedMs: 0,
    breakDurationMs: 0,
    breakAccumulatedMs: 0,
    breakSegmentStartMs: null,
    breakPaused: false,
    isLongBreak: false,
  };
}

export function startPomodoroFocusCycle(
  timerState: TimerState,
  pomodoro: PomodoroCycleState,
  nowMs: number,
): { timerState: TimerState; pomodoro: PomodoroCycleState } {
  const baseElapsedMs = computeElapsedMs(timerState, nowMs);
  const nextTimer = startTimer(timerState, nowMs);
  return {
    timerState: nextTimer,
    pomodoro: {
      ...pomodoro,
      phase: "focus",
      focusCycleBaseElapsedMs:
        pomodoro.phase === "focus" ? pomodoro.focusCycleBaseElapsedMs : baseElapsedMs,
      breakDurationMs: 0,
      breakAccumulatedMs: 0,
      breakSegmentStartMs: null,
      breakPaused: false,
      isLongBreak: false,
    },
  };
}

export function startPomodoroBreak(
  timerState: TimerState,
  pomodoro: PomodoroCycleState,
  breakMinutes: number,
  nowMs: number,
): { timerState: TimerState; pomodoro: PomodoroCycleState } {
  const pausedTimer =
    timerState.status === "running" ? pauseTimer(timerState, nowMs) : timerState;
  const breakDurationMs = Math.max(1, Math.round(breakMinutes)) * 60_000;
  return {
    timerState: pausedTimer,
    pomodoro: {
      ...pomodoro,
      phase: "break",
      breakDurationMs,
      breakAccumulatedMs: 0,
      breakSegmentStartMs: nowMs,
      breakPaused: false,
      isLongBreak: isLongBreakDurationMs(breakDurationMs),
    },
  };
}

export function computeBreakElapsedMs(
  pomodoro: PomodoroCycleState,
  nowMs: number,
): number {
  if (pomodoro.phase !== "break") {
    return 0;
  }
  if (pomodoro.breakPaused || pomodoro.breakSegmentStartMs === null) {
    return Math.max(0, pomodoro.breakAccumulatedMs);
  }
  return Math.max(
    0,
    pomodoro.breakAccumulatedMs + Math.max(0, nowMs - pomodoro.breakSegmentStartMs),
  );
}

export function toggleBreakPause(
  pomodoro: PomodoroCycleState,
  nowMs: number,
): PomodoroCycleState {
  if (pomodoro.phase !== "break") {
    return pomodoro;
  }
  if (pomodoro.breakPaused) {
    return {
      ...pomodoro,
      breakPaused: false,
      breakSegmentStartMs: nowMs,
    };
  }
  return {
    ...pomodoro,
    breakPaused: true,
    breakAccumulatedMs: computeBreakElapsedMs(pomodoro, nowMs),
    breakSegmentStartMs: null,
  };
}

function completeBreakTransition(
  pomodoro: PomodoroCycleState,
  finalBreakElapsedMs: number,
  totalFocusElapsedMs: number,
): PomodoroCycleState {
  const completedLongBreak = isLongBreakDurationMs(finalBreakElapsedMs);
  return {
    ...pomodoro,
    phase: "awaiting_focus",
    breakAccumulatedMs: finalBreakElapsedMs,
    breakSegmentStartMs: null,
    breakPaused: false,
    isLongBreak: completedLongBreak,
    continuousFocusResetElapsedMs: completedLongBreak
      ? totalFocusElapsedMs
      : pomodoro.continuousFocusResetElapsedMs,
  };
}

export function finishBreakEarly(
  pomodoro: PomodoroCycleState,
  totalFocusElapsedMs: number,
  nowMs: number,
): PomodoroCycleState {
  if (pomodoro.phase !== "break") {
    return pomodoro;
  }
  const breakElapsed = computeBreakElapsedMs(pomodoro, nowMs);
  return completeBreakTransition(pomodoro, breakElapsed, totalFocusElapsedMs);
}

export function syncPomodoroTick(
  timerState: TimerState,
  pomodoro: PomodoroCycleState,
  prefs: FocusPreferences,
  nowMs: number,
): PomodoroSyncResult {
  const focusTargetMs = Math.max(1, prefs.focusMinutes) * 60_000;
  const elapsedFocusMs = computeElapsedMs(timerState, nowMs);

  if (pomodoro.phase === "focus") {
    const cycleElapsedMs = Math.max(0, elapsedFocusMs - pomodoro.focusCycleBaseElapsedMs);
    if (timerState.status === "running" && cycleElapsedMs >= focusTargetMs) {
      const overflowMs = cycleElapsedMs - focusTargetMs;
      const exactCompletionMs = Math.max(
        timerState.activeSegmentStartMs ?? nowMs,
        nowMs - overflowMs,
      );
      const exactTimer = pauseTimer(timerState, exactCompletionMs);
      const cappedElapsedMs = pomodoro.focusCycleBaseElapsedMs + focusTargetMs;
      const normalizedTimer: TimerState = {
        ...exactTimer,
        accumulatedMs: cappedElapsedMs,
      };
      return {
        timerState: normalizedTimer,
        pomodoro: {
          ...pomodoro,
          phase: "awaiting_break",
          completedFocusCycles: pomodoro.completedFocusCycles + 1,
        },
        elapsedFocusMs: cappedElapsedMs,
        remainingPhaseMs: 0,
        transitionedEvent: "focus_completed",
      };
    }

    return {
      timerState,
      pomodoro,
      elapsedFocusMs,
      remainingPhaseMs: Math.max(0, focusTargetMs - cycleElapsedMs),
      transitionedEvent: null,
    };
  }

  if (pomodoro.phase === "break") {
    const breakElapsed = computeBreakElapsedMs(pomodoro, nowMs);
    if (!pomodoro.breakPaused && breakElapsed >= pomodoro.breakDurationMs) {
      return {
        timerState,
        pomodoro: completeBreakTransition(
          pomodoro,
          pomodoro.breakDurationMs,
          elapsedFocusMs,
        ),
        elapsedFocusMs,
        remainingPhaseMs: 0,
        transitionedEvent: "break_completed",
      };
    }

    return {
      timerState,
      pomodoro,
      elapsedFocusMs,
      remainingPhaseMs: Math.max(0, pomodoro.breakDurationMs - breakElapsed),
      transitionedEvent: null,
    };
  }

  return {
    timerState,
    pomodoro,
    elapsedFocusMs,
    remainingPhaseMs: pomodoro.phase === "idle" ? focusTargetMs : 0,
    transitionedEvent: null,
  };
}

export function computeContinuousFocusMs(
  elapsedFocusMs: number,
  pomodoro: PomodoroCycleState,
): number {
  return Math.max(0, elapsedFocusMs - pomodoro.continuousFocusResetElapsedMs);
}

export function evaluatePomodoroFatigueGuidance(
  continuousFocusMs: number,
  prefs: FocusPreferences,
): PomodoroFatigueGuidance {
  const continuousMinutes = Math.floor(Math.max(0, continuousFocusMs) / 60_000);
  const reachedFatigueThreshold = continuousMinutes >= FATIGUE_THRESHOLD_MINUTES;
  const configuredExceedsThreshold =
    prefs.focusMinutes >= FATIGUE_THRESHOLD_MINUTES;
  const shortBreakKeepsContinuousFocus =
    prefs.breakMinutes < FATIGUE_RESET_BREAK_MINUTES;
  return {
    continuousMinutes,
    reachedFatigueThreshold,
    configuredExceedsThreshold,
    shortBreakKeepsContinuousFocus,
    recommendLongBreak: reachedFatigueThreshold || configuredExceedsThreshold,
  };
}

export function formatCountdownDisplay(remainingMs: number): string {
  const totalSeconds = Math.ceil(Math.max(0, remainingMs) / 1000);
  const hours = Math.floor(totalSeconds / 3600);
  const minutes = Math.floor((totalSeconds % 3600) / 60);
  const seconds = totalSeconds % 60;
  if (hours > 0) {
    return [hours, minutes, seconds]
      .map((part) => String(part).padStart(2, "0"))
      .join(":");
  }
  return [minutes, seconds]
    .map((part) => String(part).padStart(2, "0"))
    .join(":");
}

export function formatFocusDocumentTitle(
  timerState: TimerState,
  elapsedFocusMs: number,
  prefs: FocusPreferences,
  pomodoro: PomodoroCycleState,
  remainingPhaseMs: number,
  topicName?: string | null,
): string {
  if (prefs.mode === "FREE" || pomodoro.phase === "idle") {
    return formatTimerDocumentTitle(timerState, elapsedFocusMs, topicName);
  }
  const trimmedTopic = topicName?.trim();
  const label = trimmedTopic && trimmedTopic.length > 0 ? trimmedTopic : "Foco";

  if (pomodoro.phase === "focus") {
    const formatted = formatCountdownDisplay(remainingPhaseMs);
    return timerState.status === "paused"
      ? `Pausado ${formatted} · ${label} — ${DEFAULT_DOCUMENT_TITLE}`
      : `${formatted} · ${label} — ${DEFAULT_DOCUMENT_TITLE}`;
  }
  if (pomodoro.phase === "awaiting_break") {
    return `Pausa pronta · ${label} — ${DEFAULT_DOCUMENT_TITLE}`;
  }
  if (pomodoro.phase === "break") {
    const formatted = formatCountdownDisplay(remainingPhaseMs);
    return `${pomodoro.breakPaused ? "Pausa pausada" : "Pausa"} ${formatted} · ${DEFAULT_DOCUMENT_TITLE}`;
  }
  return `Retomar foco · ${label} — ${DEFAULT_DOCUMENT_TITLE}`;
}
