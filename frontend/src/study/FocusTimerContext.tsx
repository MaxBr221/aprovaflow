import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
  type ReactNode,
} from "react";
import { useAuth } from "@/auth/AuthContext";
import {
  applyPomodoroPreset,
  computeContinuousFocusMs,
  createDefaultFocusPreferences,
  createIdlePomodoroState,
  evaluatePomodoroFatigueGuidance,
  finishBreakEarly,
  formatFocusDocumentTitle,
  startPomodoroBreak,
  startPomodoroFocusCycle,
  syncPomodoroTick,
  toggleBreakPause as togglePomodoroBreakPause,
  validatePomodoroDurations,
  type FocusPreferences,
  type PomodoroCycleEvent,
  type PomodoroCycleState,
  type PomodoroFatigueGuidance,
  type PomodoroPresetId,
  type TimerMode,
} from "@/study/pomodoro";
import {
  APROVAFLOW_IMPORT_MESSAGE_TYPE,
  parseImportedScoreboardMessage,
  type ImportedScoreboard,
} from "@/study/scoreboardImport";
import { playCycleAlertSound } from "@/study/soundAlert";
import {
  computeElapsedMs,
  createIdleTimerState,
  DEFAULT_DOCUMENT_TITLE,
  pauseTimer,
  resumeTimer,
  startTimer,
  type TimerState,
} from "@/study/timer";

const FOCUS_TIMER_STORAGE_KEY = "aprovaflow.focusTimer";
const FOCUS_PREFERENCES_STORAGE_PREFIX = "aprovaflow.focusPreferences";

export interface ActiveTimerSelection {
  planId: string;
  subjectId: string;
  topicId: string;
  topicName: string | null;
}

interface PersistedFocusTimer {
  userId: string;
  timerState: TimerState;
  pomodoroState?: PomodoroCycleState;
  activeSelection: ActiveTimerSelection | null;
  importedScoreboard: ImportedScoreboard | null;
}

interface PersistedFocusPreferences {
  userId: string;
  preferences: FocusPreferences;
}

interface FocusRuntimeState {
  timerState: TimerState;
  pomodoroState: PomodoroCycleState;
  lastTransition: { seq: number; kind: PomodoroCycleEvent } | null;
}

export interface FocusTimerContextValue {
  timerState: TimerState;
  displayElapsedMs: number;
  activeSelection: ActiveTimerSelection | null;
  importedScoreboard: ImportedScoreboard | null;
  preferences: FocusPreferences;
  pomodoroState: PomodoroCycleState;
  remainingPhaseMs: number;
  fatigueGuidance: PomodoroFatigueGuidance;
  start: (selection?: ActiveTimerSelection | null) => void;
  pause: () => void;
  resume: () => void;
  discard: () => void;
  setActiveSelection: (selection: ActiveTimerSelection | null) => void;
  setImportedScoreboard: (scoreboard: ImportedScoreboard | null) => void;
  setMode: (mode: TimerMode) => void;
  selectPreset: (preset: Exclude<PomodoroPresetId, "CUSTOM">) => void;
  enableCustomMode: () => void;
  updateCustomDurations: (
    focusMinutes: number,
    breakMinutes: number,
  ) => { ok: true } | { ok: false; error: string };
  toggleSound: () => void;
  startBreak: (customBreakMinutes?: number) => void;
  toggleBreakPause: () => void;
  skipBreakToReadyFocus: () => void;
  zenMode: boolean;
  setZenMode: (enabled: boolean) => void;
  toggleZenMode: () => void;
}

const FocusTimerContext = createContext<FocusTimerContextValue | null>(null);

function isRuntimeIdle(runtime: FocusRuntimeState): boolean {
  return (
    runtime.timerState.status === "idle" &&
    runtime.pomodoroState.phase === "idle"
  );
}

export function FocusTimerProvider({ children }: { children: ReactNode }) {
  const { status, user } = useAuth();
  const userId = user?.id ?? null;

  return (
    <FocusTimerSession
      key={userId ?? "guest"}
      userId={userId}
      clearOnUnauthenticated={status === "unauthenticated"}
    >
      {children}
    </FocusTimerSession>
  );
}

function FocusTimerSession({
  children,
  userId,
  clearOnUnauthenticated,
}: {
  children: ReactNode;
  userId: string | null;
  clearOnUnauthenticated: boolean;
}) {
  const initialPreferences = useMemo(
    () => loadPersistedPreferences(userId) ?? createDefaultFocusPreferences(),
    [userId],
  );
  const initialSnapshot = useMemo(() => loadPersistedTimer(userId), [userId]);

  const [preferences, setPreferences] = useState<FocusPreferences>(initialPreferences);
  const [runtime, setRuntime] = useState<FocusRuntimeState>(() => ({
    timerState: initialSnapshot?.timerState ?? createIdleTimerState(),
    pomodoroState: initialSnapshot?.pomodoroState ?? createIdlePomodoroState(),
    lastTransition: null,
  }));
  const [activeSelection, setActiveSelection] = useState<ActiveTimerSelection | null>(
    () => initialSnapshot?.activeSelection ?? null,
  );
  const [importedScoreboard, setImportedScoreboard] = useState<ImportedScoreboard | null>(
    () => initialSnapshot?.importedScoreboard ?? null,
  );
  const [zenMode, setZenModeState] = useState(false);

  const initialTick = useMemo(
    () =>
      syncPomodoroTick(
        initialSnapshot?.timerState ?? createIdleTimerState(),
        initialSnapshot?.pomodoroState ?? createIdlePomodoroState(),
        initialPreferences,
        Date.now(),
      ),
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [],
  );

  const [displayElapsedMs, setDisplayElapsedMs] = useState<number>(
    initialTick.elapsedFocusMs,
  );
  const [remainingPhaseMs, setRemainingPhaseMs] = useState<number>(
    initialTick.remainingPhaseMs,
  );

  const lastPlayedTransitionSeqRef = useRef(0);

  // Limpa armazenamento ativo ao encerrar sessão (logout / 401), preservando preferências por estudante
  useEffect(() => {
    if (!clearOnUnauthenticated) {
      return;
    }
    clearPersistedTimer();
    document.title = DEFAULT_DOCUMENT_TITLE;
  }, [clearOnUnauthenticated]);

  // Persiste preferências isoladas por estudante (Livre vs Pomodoro, presets e som)
  useEffect(() => {
    if (!userId) {
      return;
    }
    savePersistedPreferences(userId, preferences);
  }, [userId, preferences]);

  // Persiste estado ativo (em foco, pausado ou em etapa/pausa Pomodoro)
  useEffect(() => {
    if (!userId) {
      return;
    }
    if (isRuntimeIdle(runtime)) {
      clearPersistedTimer();
      return;
    }
    savePersistedTimer({
      userId,
      timerState: runtime.timerState,
      pomodoroState: runtime.pomodoroState,
      activeSelection,
      importedScoreboard,
    });
  }, [userId, runtime, activeSelection, importedScoreboard]);

  // Emite alerta sonoro Web Audio uma única vez por troca de etapa
  useEffect(() => {
    const transition = runtime.lastTransition;
    if (!transition || transition.seq <= lastPlayedTransitionSeqRef.current) {
      return;
    }
    lastPlayedTransitionSeqRef.current = transition.seq;
    if (preferences.soundEnabled) {
      playCycleAlertSound(transition.kind);
    }
  }, [runtime.lastTransition, preferences.soundEnabled]);

  // Sincroniza visor, título da aba e transições automáticas por timestamp (foco e pausa)
  useEffect(() => {
    const syncClock = () => {
      const now = Date.now();
      const shouldAutoTransition =
        preferences.mode === "POMODORO" &&
        ((runtime.pomodoroState.phase === "focus" &&
          runtime.timerState.status === "running") ||
          (runtime.pomodoroState.phase === "break" &&
            !runtime.pomodoroState.breakPaused));

      const synced = syncPomodoroTick(
        runtime.timerState,
        runtime.pomodoroState,
        preferences,
        now,
      );

      setDisplayElapsedMs(synced.elapsedFocusMs);
      setRemainingPhaseMs(synced.remainingPhaseMs);
      document.title = formatFocusDocumentTitle(
        synced.timerState,
        synced.elapsedFocusMs,
        preferences,
        synced.pomodoro,
        synced.remainingPhaseMs,
        activeSelection?.topicName,
      );

      if (shouldAutoTransition && synced.transitionedEvent !== null) {
        setRuntime((prev) => {
          const check = syncPomodoroTick(
            prev.timerState,
            prev.pomodoroState,
            preferences,
            now,
          );
          if (check.transitionedEvent === null) {
            return prev;
          }
          return {
            timerState: check.timerState,
            pomodoroState: check.pomodoro,
            lastTransition: {
              seq: (prev.lastTransition?.seq ?? 0) + 1,
              kind: check.transitionedEvent,
            },
          };
        });
      }
    };

    syncClock();

    const isTicking =
      runtime.timerState.status === "running" ||
      (preferences.mode === "POMODORO" &&
        runtime.pomodoroState.phase === "break" &&
        !runtime.pomodoroState.breakPaused);

    if (!isTicking) {
      return;
    }

    const intervalId = window.setInterval(syncClock, 250);
    document.addEventListener("visibilitychange", syncClock);

    return () => {
      window.clearInterval(intervalId);
      document.removeEventListener("visibilitychange", syncClock);
    };
  }, [runtime, preferences, activeSelection?.topicName]);

  // Recebe placar enviado pela extensão via window.postMessage na mesma origem
  useEffect(() => {
    function handleWindowMessage(event: MessageEvent) {
      if (event.source !== window || event.origin !== window.location.origin) {
        return;
      }
      const parsed = parseImportedScoreboardMessage(event.data);
      if (!parsed) {
        return;
      }
      setImportedScoreboard(parsed);
    }

    window.addEventListener("message", handleWindowMessage);
    return () => window.removeEventListener("message", handleWindowMessage);
  }, []);

  const start = useCallback(
    (selection?: ActiveTimerSelection | null) => {
      const now = Date.now();
      if (selection) {
        setActiveSelection(selection);
      }
      setRuntime((prev) => {
        if (preferences.mode === "POMODORO") {
          const started = startPomodoroFocusCycle(
            prev.timerState,
            prev.pomodoroState,
            now,
          );
          return {
            timerState: started.timerState,
            pomodoroState: started.pomodoro,
            lastTransition: prev.lastTransition,
          };
        }
        return {
          timerState: startTimer(prev.timerState, now),
          pomodoroState: prev.pomodoroState,
          lastTransition: prev.lastTransition,
        };
      });
    },
    [preferences.mode],
  );

  const pause = useCallback(() => {
    const now = Date.now();
    setRuntime((prev) => ({
      ...prev,
      timerState: pauseTimer(prev.timerState, now),
    }));
  }, []);

  const resume = useCallback(() => {
    const now = Date.now();
    setRuntime((prev) => ({
      ...prev,
      timerState: resumeTimer(prev.timerState, now),
    }));
  }, []);

  const discard = useCallback(() => {
    const idleTimer = createIdleTimerState();
    const idlePomodoro = createIdlePomodoroState();
    setRuntime({
      timerState: idleTimer,
      pomodoroState: idlePomodoro,
      lastTransition: null,
    });
    setDisplayElapsedMs(0);
    setRemainingPhaseMs(
      preferences.mode === "POMODORO" ? preferences.focusMinutes * 60_000 : 0,
    );
    clearPersistedTimer();
    document.title = DEFAULT_DOCUMENT_TITLE;
  }, [preferences.mode, preferences.focusMinutes]);

  const setMode = useCallback(
    (mode: TimerMode) => {
      if (!isRuntimeIdle(runtime)) {
        return;
      }
      setPreferences((prev) => ({ ...prev, mode }));
    },
    [runtime],
  );

  const selectPreset = useCallback(
    (preset: Exclude<PomodoroPresetId, "CUSTOM">) => {
      if (!isRuntimeIdle(runtime)) {
        return;
      }
      setPreferences((prev) => applyPomodoroPreset(prev, preset));
    },
    [runtime],
  );

  const enableCustomMode = useCallback(() => {
    if (!isRuntimeIdle(runtime)) {
      return;
    }
    setPreferences((prev) => ({ ...prev, preset: "CUSTOM" }));
  }, [runtime]);

  const updateCustomDurations = useCallback(
    (focusMinutes: number, breakMinutes: number) => {
      if (!isRuntimeIdle(runtime)) {
        return {
          ok: false as const,
          error: "Encerre ou descarte a etapa atual antes de alterar as durações.",
        };
      }
      const validation = validatePomodoroDurations(focusMinutes, breakMinutes);
      if (!validation.ok) {
        return validation;
      }
      setPreferences((prev) => ({
        ...prev,
        preset: "CUSTOM",
        focusMinutes: validation.focusMinutes,
        breakMinutes: validation.breakMinutes,
      }));
      return { ok: true as const };
    },
    [runtime],
  );

  const toggleSound = useCallback(() => {
    setPreferences((prev) => ({ ...prev, soundEnabled: !prev.soundEnabled }));
  }, []);

  const startBreak = useCallback(
    (customBreakMinutes?: number) => {
      const now = Date.now();
      const targetBreakMinutes = customBreakMinutes ?? preferences.breakMinutes;
      setRuntime((prev) => {
        const started = startPomodoroBreak(
          prev.timerState,
          prev.pomodoroState,
          targetBreakMinutes,
          now,
        );
        return {
          timerState: started.timerState,
          pomodoroState: started.pomodoro,
          lastTransition: prev.lastTransition,
        };
      });
    },
    [preferences.breakMinutes],
  );

  const toggleBreakPause = useCallback(() => {
    const now = Date.now();
    setRuntime((prev) => ({
      ...prev,
      pomodoroState: togglePomodoroBreakPause(prev.pomodoroState, now),
    }));
  }, []);

  const skipBreakToReadyFocus = useCallback(() => {
    const now = Date.now();
    setRuntime((prev) => ({
      ...prev,
      pomodoroState: finishBreakEarly(
        prev.pomodoroState,
        computeElapsedMs(prev.timerState, now),
        now,
      ),
    }));
  }, []);

  const setZenMode = useCallback((enabled: boolean) => {
    setZenModeState(enabled);
  }, []);

  const toggleZenMode = useCallback(() => {
    setZenModeState((current) => !current);
  }, []);

  const fatigueGuidance = useMemo(() => {
    const continuousFocusMs = computeContinuousFocusMs(
      displayElapsedMs,
      runtime.pomodoroState,
    );
    return evaluatePomodoroFatigueGuidance(continuousFocusMs, preferences);
  }, [displayElapsedMs, runtime.pomodoroState, preferences]);

  const value = useMemo<FocusTimerContextValue>(
    () => ({
      timerState: runtime.timerState,
      displayElapsedMs,
      activeSelection,
      importedScoreboard,
      preferences,
      pomodoroState: runtime.pomodoroState,
      remainingPhaseMs,
      fatigueGuidance,
      start,
      pause,
      resume,
      discard,
      setActiveSelection,
      setImportedScoreboard,
      setMode,
      selectPreset,
      enableCustomMode,
      updateCustomDurations,
      toggleSound,
      startBreak,
      toggleBreakPause,
      skipBreakToReadyFocus,
      zenMode,
      setZenMode,
      toggleZenMode,
    }),
    [
      runtime.timerState,
      runtime.pomodoroState,
      displayElapsedMs,
      activeSelection,
      importedScoreboard,
      preferences,
      remainingPhaseMs,
      fatigueGuidance,
      start,
      pause,
      resume,
      discard,
      setMode,
      selectPreset,
      enableCustomMode,
      updateCustomDurations,
      toggleSound,
      startBreak,
      toggleBreakPause,
      skipBreakToReadyFocus,
      zenMode,
      setZenMode,
      toggleZenMode,
    ],
  );

  return (
    <FocusTimerContext.Provider value={value}>
      {children}
    </FocusTimerContext.Provider>
  );
}

export function useFocusTimer(): FocusTimerContextValue {
  const ctx = useContext(FocusTimerContext);
  if (!ctx) {
    throw new Error("useFocusTimer deve ser usado dentro de FocusTimerProvider.");
  }
  return ctx;
}

export function useOptionalFocusTimer(): FocusTimerContextValue | null {
  return useContext(FocusTimerContext);
}

function getPreferencesStorageKey(userId: string): string {
  return `${FOCUS_PREFERENCES_STORAGE_PREFIX}.${userId}`;
}

function loadPersistedPreferences(userId: string | null): FocusPreferences | null {
  if (!userId) {
    return null;
  }
  try {
    const raw = localStorage.getItem(getPreferencesStorageKey(userId));
    if (!raw) {
      return null;
    }
    const parsed = JSON.parse(raw) as Partial<PersistedFocusPreferences> | null;
    if (!parsed || parsed.userId !== userId || !parsed.preferences) {
      return null;
    }
    const defaults = createDefaultFocusPreferences();
    const p = parsed.preferences as Partial<FocusPreferences>;
    const mode: TimerMode = p.mode === "POMODORO" ? "POMODORO" : "FREE";
    const preset: PomodoroPresetId =
      p.preset === "50_10" || p.preset === "CUSTOM" ? p.preset : "25_5";
    const durations = validatePomodoroDurations(
      p.focusMinutes ?? defaults.focusMinutes,
      p.breakMinutes ?? defaults.breakMinutes,
    );
    return {
      mode,
      preset,
      focusMinutes: durations.ok ? durations.focusMinutes : defaults.focusMinutes,
      breakMinutes: durations.ok ? durations.breakMinutes : defaults.breakMinutes,
      soundEnabled:
        typeof p.soundEnabled === "boolean"
          ? p.soundEnabled
          : defaults.soundEnabled,
    };
  } catch {
    return null;
  }
}

function savePersistedPreferences(
  userId: string,
  preferences: FocusPreferences,
): void {
  try {
    localStorage.setItem(
      getPreferencesStorageKey(userId),
      JSON.stringify({ userId, preferences }),
    );
  } catch {
    // Ignora falhas de quota/privacidade mantendo estado em memória.
  }
}

function loadPersistedTimer(userId: string | null): PersistedFocusTimer | null {
  if (!userId) {
    return null;
  }
  try {
    const raw = localStorage.getItem(FOCUS_TIMER_STORAGE_KEY);
    if (!raw) {
      return null;
    }
    const parsed = JSON.parse(raw) as Partial<PersistedFocusTimer> | null;
    if (!parsed || parsed.userId !== userId || !isValidPersistedTimerState(parsed.timerState)) {
      return null;
    }

    const selection = isValidSelection(parsed.activeSelection)
      ? parsed.activeSelection
      : null;

    const scoreboard = parsed.importedScoreboard
      ? parseImportedScoreboardMessage({
          type: APROVAFLOW_IMPORT_MESSAGE_TYPE,
          payload: parsed.importedScoreboard,
        })
      : null;

    const pomodoroState = isValidPomodoroState(parsed.pomodoroState)
      ? parsed.pomodoroState
      : createIdlePomodoroState();

    return {
      userId,
      timerState: parsed.timerState,
      pomodoroState,
      activeSelection: selection,
      importedScoreboard: scoreboard,
    };
  } catch {
    return null;
  }
}

function savePersistedTimer(snapshot: PersistedFocusTimer): void {
  try {
    localStorage.setItem(FOCUS_TIMER_STORAGE_KEY, JSON.stringify(snapshot));
  } catch {
    // Ignora quota/privacidade do navegador mantendo estado em memória.
  }
}

function clearPersistedTimer(): void {
  try {
    localStorage.removeItem(FOCUS_TIMER_STORAGE_KEY);
  } catch {
    // Ignora falhas de acesso ao storage.
  }
}

function isValidPersistedTimerState(value: unknown): value is TimerState {
  if (typeof value !== "object" || value === null) {
    return false;
  }
  const state = value as Partial<TimerState>;
  if (state.status !== "running" && state.status !== "paused") {
    return false;
  }
  if (
    typeof state.accumulatedMs !== "number" ||
    !Number.isFinite(state.accumulatedMs) ||
    state.accumulatedMs < 0
  ) {
    return false;
  }
  if (
    state.firstStartedAtMs !== null &&
    (typeof state.firstStartedAtMs !== "number" || !Number.isFinite(state.firstStartedAtMs))
  ) {
    return false;
  }
  if (state.status === "running") {
    return (
      typeof state.activeSegmentStartMs === "number" &&
      Number.isFinite(state.activeSegmentStartMs)
    );
  }
  return state.activeSegmentStartMs === null;
}

function isValidPomodoroState(value: unknown): value is PomodoroCycleState {
  if (typeof value !== "object" || value === null) {
    return false;
  }
  const p = value as Partial<PomodoroCycleState>;
  const validPhase =
    p.phase === "idle" ||
    p.phase === "focus" ||
    p.phase === "awaiting_break" ||
    p.phase === "break" ||
    p.phase === "awaiting_focus";
  if (!validPhase) {
    return false;
  }
  if (
    typeof p.completedFocusCycles !== "number" ||
    !Number.isInteger(p.completedFocusCycles) ||
    p.completedFocusCycles < 0 ||
    typeof p.focusCycleBaseElapsedMs !== "number" ||
    p.focusCycleBaseElapsedMs < 0 ||
    typeof p.continuousFocusResetElapsedMs !== "number" ||
    p.continuousFocusResetElapsedMs < 0 ||
    typeof p.breakDurationMs !== "number" ||
    p.breakDurationMs < 0 ||
    typeof p.breakAccumulatedMs !== "number" ||
    p.breakAccumulatedMs < 0 ||
    typeof p.breakPaused !== "boolean" ||
    typeof p.isLongBreak !== "boolean"
  ) {
    return false;
  }
  return (
    p.breakSegmentStartMs === null ||
    (typeof p.breakSegmentStartMs === "number" && Number.isFinite(p.breakSegmentStartMs))
  );
}

function isValidSelection(value: unknown): value is ActiveTimerSelection {
  if (typeof value !== "object" || value === null) {
    return false;
  }
  const candidate = value as Partial<ActiveTimerSelection>;
  return (
    typeof candidate.planId === "string" &&
    typeof candidate.subjectId === "string" &&
    typeof candidate.topicId === "string" &&
    (candidate.topicName === null || typeof candidate.topicName === "string")
  );
}
