import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from "react";
import { useAuth } from "@/auth/AuthContext";
import {
  APROVAFLOW_IMPORT_MESSAGE_TYPE,
  parseImportedScoreboardMessage,
  type ImportedScoreboard,
} from "@/study/scoreboardImport";
import {
  computeElapsedMs,
  createIdleTimerState,
  DEFAULT_DOCUMENT_TITLE,
  formatTimerDocumentTitle,
  pauseTimer,
  resumeTimer,
  startTimer,
  type TimerState,
} from "@/study/timer";

const FOCUS_TIMER_STORAGE_KEY = "aprovaflow.focusTimer";

export interface ActiveTimerSelection {
  planId: string;
  subjectId: string;
  topicId: string;
  topicName: string | null;
}

interface PersistedFocusTimer {
  userId: string;
  timerState: TimerState;
  activeSelection: ActiveTimerSelection | null;
  importedScoreboard: ImportedScoreboard | null;
}

export interface FocusTimerContextValue {
  timerState: TimerState;
  displayElapsedMs: number;
  activeSelection: ActiveTimerSelection | null;
  importedScoreboard: ImportedScoreboard | null;
  start: (selection?: ActiveTimerSelection | null) => void;
  pause: () => void;
  resume: () => void;
  discard: () => void;
  setActiveSelection: (selection: ActiveTimerSelection | null) => void;
  setImportedScoreboard: (scoreboard: ImportedScoreboard | null) => void;
}

const FocusTimerContext = createContext<FocusTimerContextValue | null>(null);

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
  const initialSnapshot = useMemo(() => loadPersistedTimer(userId), [userId]);

  const [timerState, setTimerState] = useState<TimerState>(
    () => initialSnapshot?.timerState ?? createIdleTimerState(),
  );
  const [activeSelection, setActiveSelection] = useState<ActiveTimerSelection | null>(
    () => initialSnapshot?.activeSelection ?? null,
  );
  const [importedScoreboard, setImportedScoreboard] = useState<ImportedScoreboard | null>(
    () => initialSnapshot?.importedScoreboard ?? null,
  );
  const [displayElapsedMs, setDisplayElapsedMs] = useState<number>(() =>
    computeElapsedMs(initialSnapshot?.timerState ?? createIdleTimerState(), Date.now()),
  );

  // Limpa armazenamento ao encerrar sessão (logout / 401)
  useEffect(() => {
    if (!clearOnUnauthenticated) {
      return;
    }
    clearPersistedTimer();
    document.title = DEFAULT_DOCUMENT_TITLE;
  }, [clearOnUnauthenticated]);

  // Persiste estado enquanto o cronômetro estiver ativo ou pausado
  useEffect(() => {
    if (!userId) {
      return;
    }
    if (timerState.status === "idle") {
      clearPersistedTimer();
      return;
    }
    savePersistedTimer({
      userId,
      timerState,
      activeSelection,
      importedScoreboard,
    });
  }, [userId, timerState, activeSelection, importedScoreboard]);

  // Sincroniza visor e título da aba (inclusive navegando entre telas)
  useEffect(() => {
    const syncClock = () => {
      const elapsed = computeElapsedMs(timerState, Date.now());
      setDisplayElapsedMs(elapsed);
      document.title = formatTimerDocumentTitle(
        timerState,
        elapsed,
        activeSelection?.topicName,
      );
    };

    syncClock();

    if (timerState.status !== "running") {
      return;
    }

    const intervalId = window.setInterval(syncClock, 250);
    document.addEventListener("visibilitychange", syncClock);

    return () => {
      window.clearInterval(intervalId);
      document.removeEventListener("visibilitychange", syncClock);
    };
  }, [timerState, activeSelection?.topicName]);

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

  const start = useCallback((selection?: ActiveTimerSelection | null) => {
    const now = Date.now();
    if (selection) {
      setActiveSelection(selection);
    }
    setTimerState((prev) => {
      const next = startTimer(prev, now);
      setDisplayElapsedMs(computeElapsedMs(next, now));
      return next;
    });
  }, []);

  const pause = useCallback(() => {
    const now = Date.now();
    setTimerState((prev) => {
      const next = pauseTimer(prev, now);
      setDisplayElapsedMs(computeElapsedMs(next, now));
      return next;
    });
  }, []);

  const resume = useCallback(() => {
    const now = Date.now();
    setTimerState((prev) => {
      const next = resumeTimer(prev, now);
      setDisplayElapsedMs(computeElapsedMs(next, now));
      return next;
    });
  }, []);

  const discard = useCallback(() => {
    setTimerState(createIdleTimerState());
    setDisplayElapsedMs(0);
    clearPersistedTimer();
  }, []);

  const value = useMemo<FocusTimerContextValue>(
    () => ({
      timerState,
      displayElapsedMs,
      activeSelection,
      importedScoreboard,
      start,
      pause,
      resume,
      discard,
      setActiveSelection,
      setImportedScoreboard,
    }),
    [
      timerState,
      displayElapsedMs,
      activeSelection,
      importedScoreboard,
      start,
      pause,
      resume,
      discard,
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

    return {
      userId,
      timerState: parsed.timerState,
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
