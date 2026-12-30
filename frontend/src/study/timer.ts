export type TimerStatus = "idle" | "running" | "paused";

export const DEFAULT_DOCUMENT_TITLE = "AprovaFlow";

export interface TimerState {
  status: TimerStatus;
  accumulatedMs: number;
  activeSegmentStartMs: number | null;
  firstStartedAtMs: number | null;
}

export function createIdleTimerState(): TimerState {
  return {
    status: "idle",
    accumulatedMs: 0,
    activeSegmentStartMs: null,
    firstStartedAtMs: null,
  };
}

export function startTimer(state: TimerState, nowMs: number): TimerState {
  if (state.status === "running") {
    return state;
  }
  return {
    status: "running",
    accumulatedMs: state.accumulatedMs,
    activeSegmentStartMs: nowMs,
    firstStartedAtMs: state.firstStartedAtMs ?? nowMs,
  };
}

export function pauseTimer(state: TimerState, nowMs: number): TimerState {
  if (state.status !== "running") {
    return state;
  }
  return {
    status: "paused",
    accumulatedMs: computeElapsedMs(state, nowMs),
    activeSegmentStartMs: null,
    firstStartedAtMs: state.firstStartedAtMs,
  };
}

export function resumeTimer(state: TimerState, nowMs: number): TimerState {
  return startTimer(state, nowMs);
}

export function computeElapsedMs(state: TimerState, nowMs: number): number {
  if (state.status !== "running" || state.activeSegmentStartMs === null) {
    return Math.max(0, state.accumulatedMs);
  }
  const activeDelta = Math.max(0, nowMs - state.activeSegmentStartMs);
  return Math.max(0, state.accumulatedMs + activeDelta);
}

export function computeSessionDurationSeconds(elapsedMs: number): number {
  if (elapsedMs <= 0) {
    return 0;
  }
  return Math.max(1, Math.round(elapsedMs / 1000));
}

export function formatTimerDisplay(elapsedMs: number): string {
  const totalSeconds = Math.max(0, Math.floor(elapsedMs / 1000));
  const hours = Math.floor(totalSeconds / 3600);
  const minutes = Math.floor((totalSeconds % 3600) / 60);
  const seconds = totalSeconds % 60;
  return [hours, minutes, seconds]
    .map((part) => String(part).padStart(2, "0"))
    .join(":");
}

export function formatTimerDocumentTitle(
  state: TimerState,
  elapsedMs: number,
  topicName?: string | null,
): string {
  if (state.status === "idle") {
    return DEFAULT_DOCUMENT_TITLE;
  }
  const formatted = formatTimerDisplay(elapsedMs);
  if (state.status === "paused") {
    return `Pausado ${formatted} · ${DEFAULT_DOCUMENT_TITLE}`;
  }
  const trimmedTopic = topicName?.trim();
  const label = trimmedTopic && trimmedTopic.length > 0 ? trimmedTopic : "Foco";
  return `${formatted} · ${label} — ${DEFAULT_DOCUMENT_TITLE}`;
}
