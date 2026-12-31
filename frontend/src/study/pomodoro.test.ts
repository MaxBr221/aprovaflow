import { describe, expect, it } from "vitest";
import {
  applyPomodoroPreset,
  computeContinuousFocusMs,
  createDefaultFocusPreferences,
  createIdlePomodoroState,
  evaluatePomodoroFatigueGuidance,
  finishBreakEarly,
  formatCountdownDisplay,
  formatFocusDocumentTitle,
  startPomodoroBreak,
  startPomodoroFocusCycle,
  syncPomodoroTick,
  toggleBreakPause,
  validatePomodoroDurations,
} from "./pomodoro";
import {
  computeElapsedMs,
  computeSessionDurationSeconds,
  createIdleTimerState,
  DEFAULT_DOCUMENT_TITLE,
  pauseTimer,
  resumeTimer,
} from "./timer";

describe("Modo Pomodoro e integração com Termômetro de Fadiga (EVL-04)", () => {
  it("disponibiliza Modo Livre por padrão, aplica presets 25/5 e 50/10 e valida durações personalizadas", () => {
    const defaults = createDefaultFocusPreferences();
    expect(defaults).toEqual({
      mode: "FREE",
      preset: "25_5",
      focusMinutes: 25,
      breakMinutes: 5,
      soundEnabled: true,
    });

    const preset50 = applyPomodoroPreset({ ...defaults, mode: "POMODORO" }, "50_10");
    expect(preset50.preset).toBe("50_10");
    expect(preset50.focusMinutes).toBe(50);
    expect(preset50.breakMinutes).toBe(10);

    expect(validatePomodoroDurations(40, 8)).toEqual({
      ok: true,
      focusMinutes: 40,
      breakMinutes: 8,
    });
    expect(validatePomodoroDurations(0, 5).ok).toBe(false);
    expect(validatePomodoroDurations(121, 5).ok).toBe(false);
    expect(validatePomodoroDurations(25, 0).ok).toBe(false);
    expect(validatePomodoroDurations(25, 31).ok).toBe(false);
    expect(validatePomodoroDurations(25.5, 5).ok).toBe(false);
  });

  it("corta o ciclo exatamente no alvo mesmo após salto em segundo plano e isola pausa da duração líquida", () => {
    const prefs = {
      ...createDefaultFocusPreferences(),
      mode: "POMODORO" as const,
      preset: "25_5" as const,
      focusMinutes: 25,
      breakMinutes: 5,
    };

    const t0 = Date.parse("2026-12-30T14:00:00.000Z");
    const started = startPomodoroFocusCycle(
      createIdleTimerState(),
      createIdlePomodoroState(),
      t0,
    );
    expect(started.pomodoro.phase).toBe("focus");
    expect(started.timerState.status).toBe("running");

    // Avança 10 min de foco
    const tick10 = syncPomodoroTick(started.timerState, started.pomodoro, prefs, t0 + 10 * 60_000);
    expect(tick10.transitionedEvent).toBeNull();
    expect(formatCountdownDisplay(tick10.remainingPhaseMs)).toBe("15:00");
    expect(tick10.elapsedFocusMs).toBe(10 * 60_000);

    // Simula aba em segundo plano passando 27 min desde o início (2 min além do bloco de 25 min)
    const afterOverflow = syncPomodoroTick(
      tick10.timerState,
      tick10.pomodoro,
      prefs,
      t0 + 27 * 60_000,
    );
    expect(afterOverflow.transitionedEvent).toBe("focus_completed");
    expect(afterOverflow.pomodoro.phase).toBe("awaiting_break");
    expect(afterOverflow.pomodoro.completedFocusCycles).toBe(1);
    expect(afterOverflow.timerState.status).toBe("paused");
    // Duração líquida travada exatamente em 25:00 (1500s) sem contar os 2 min excedentes
    expect(afterOverflow.elapsedFocusMs).toBe(25 * 60_000);
    expect(computeSessionDurationSeconds(afterOverflow.elapsedFocusMs)).toBe(1500);

    // Inicia pausa de 5 min em t1 -> duração líquida NÃO aumenta durante a pausa
    const t1 = t0 + 27 * 60_000;
    const inBreak = startPomodoroBreak(
      afterOverflow.timerState,
      afterOverflow.pomodoro,
      5,
      t1,
    );
    expect(inBreak.pomodoro.phase).toBe("break");
    expect(inBreak.pomodoro.isLongBreak).toBe(false);

    const midBreak = syncPomodoroTick(inBreak.timerState, inBreak.pomodoro, prefs, t1 + 2 * 60_000);
    expect(formatCountdownDisplay(midBreak.remainingPhaseMs)).toBe("03:00");
    expect(midBreak.elapsedFocusMs).toBe(25 * 60_000);

    // Pausa e retoma a própria pausa
    const pausedBreak = toggleBreakPause(midBreak.pomodoro, t1 + 2 * 60_000);
    expect(pausedBreak.breakPaused).toBe(true);
    const resumedBreak = toggleBreakPause(pausedBreak, t1 + 4 * 60_000);
    expect(resumedBreak.breakPaused).toBe(false);

    // Conclui os últimos 3 min da pausa -> awaiting_focus, foco líquido continua 25 min
    const breakDone = syncPomodoroTick(inBreak.timerState, resumedBreak, prefs, t1 + 7 * 60_000);
    expect(breakDone.transitionedEvent).toBe("break_completed");
    expect(breakDone.pomodoro.phase).toBe("awaiting_focus");
    expect(computeElapsedMs(breakDone.timerState, t1 + 7 * 60_000)).toBe(25 * 60_000);

    // Inicia ciclo 2 e completa mais 25 min -> total líquido = 50 min (3000s)
    const t2 = t1 + 7 * 60_000;
    const cycle2 = startPomodoroFocusCycle(breakDone.timerState, breakDone.pomodoro, t2);
    const midCycle2 = syncPomodoroTick(cycle2.timerState, cycle2.pomodoro, prefs, t2 + 5 * 60_000);
    expect(formatCountdownDisplay(midCycle2.remainingPhaseMs)).toBe("20:00");
    expect(midCycle2.elapsedFocusMs).toBe(30 * 60_000);

    const endCycle2 = syncPomodoroTick(midCycle2.timerState, midCycle2.pomodoro, prefs, t2 + 25 * 60_000);
    expect(endCycle2.transitionedEvent).toBe("focus_completed");
    expect(endCycle2.pomodoro.completedFocusCycles).toBe(2);
    expect(endCycle2.elapsedFocusMs).toBe(50 * 60_000);
    expect(computeSessionDurationSeconds(endCycle2.elapsedFocusMs)).toBe(3000);
  });

  it("integra limites de 15 min e 60 min do Termômetro de Fadiga e reinicia bloco contínuo após pausa longa", () => {
    const prefs = {
      ...createDefaultFocusPreferences(),
      mode: "POMODORO" as const,
      preset: "50_10" as const,
      focusMinutes: 30,
      breakMinutes: 5,
    };

    const t0 = Date.parse("2026-12-30T15:00:00.000Z");
    const c1Start = startPomodoroFocusCycle(createIdleTimerState(), createIdlePomodoroState(), t0);
    const c1End = syncPomodoroTick(c1Start.timerState, c1Start.pomodoro, prefs, t0 + 30 * 60_000);

    // Pausa de 5 min (< 15 min) NÃO zera o bloco contínuo
    const b1Start = startPomodoroBreak(c1End.timerState, c1End.pomodoro, 5, t0 + 30 * 60_000);
    const b1End = syncPomodoroTick(b1Start.timerState, b1Start.pomodoro, prefs, t0 + 35 * 60_000);

    const continuousAfterShortBreak = computeContinuousFocusMs(b1End.elapsedFocusMs, b1End.pomodoro);
    expect(continuousAfterShortBreak).toBe(30 * 60_000);
    const guidanceBefore60 = evaluatePomodoroFatigueGuidance(continuousAfterShortBreak, prefs);
    expect(guidanceBefore60.reachedFatigueThreshold).toBe(false);
    expect(guidanceBefore60.shortBreakKeepsContinuousFocus).toBe(true);
    expect(guidanceBefore60.recommendLongBreak).toBe(false);

    // Segundo ciclo de 30 min -> 60 min contínuos acumulados (atinge limite do Termômetro)
    const c2Start = startPomodoroFocusCycle(b1End.timerState, b1End.pomodoro, t0 + 35 * 60_000);
    const c2End = syncPomodoroTick(c2Start.timerState, c2Start.pomodoro, prefs, t0 + 65 * 60_000);
    const continuousAt60 = computeContinuousFocusMs(c2End.elapsedFocusMs, c2End.pomodoro);
    expect(continuousAt60).toBe(60 * 60_000);

    const guidanceAt60 = evaluatePomodoroFatigueGuidance(continuousAt60, prefs);
    expect(guidanceAt60.reachedFatigueThreshold).toBe(true);
    expect(guidanceAt60.recommendLongBreak).toBe(true);

    // Executa pausa longa de 15 min -> ao concluir, o contador contínuo reinicia para 0 (mantendo 60 min líquidos da sessão)
    const longBreakStart = startPomodoroBreak(c2End.timerState, c2End.pomodoro, 15, t0 + 65 * 60_000);
    expect(longBreakStart.pomodoro.isLongBreak).toBe(true);
    const longBreakDone = syncPomodoroTick(
      longBreakStart.timerState,
      longBreakStart.pomodoro,
      prefs,
      t0 + 80 * 60_000,
    );
    expect(longBreakDone.elapsedFocusMs).toBe(60 * 60_000);
    expect(computeContinuousFocusMs(longBreakDone.elapsedFocusMs, longBreakDone.pomodoro)).toBe(0);

    // Encerrar pausa longa antes dos 15 min não marca isLongBreak nem reinicia foco contínuo
    const pausedEarlyBreak = startPomodoroBreak(
      c2End.timerState,
      c2End.pomodoro,
      20,
      t0 + 80 * 60_000,
    );
    const abortedAt10 = finishBreakEarly(
      pausedEarlyBreak.pomodoro,
      longBreakDone.elapsedFocusMs,
      t0 + 90 * 60_000,
    );
    expect(abortedAt10.phase).toBe("awaiting_focus");
    expect(abortedAt10.isLongBreak).toBe(false);

    const completedAfter16MinBreak = startPomodoroBreak(
      c2End.timerState,
      c2End.pomodoro,
      20,
      t0 + 95 * 60_000,
    );
    const finishedEarlyAfter16Min = finishBreakEarly(
      completedAfter16MinBreak.pomodoro,
      longBreakDone.elapsedFocusMs,
      t0 + 111 * 60_000,
    );
    expect(finishedEarlyAfter16Min.phase).toBe("awaiting_focus");
    expect(finishedEarlyAfter16Min.isLongBreak).toBe(true);
    expect(finishedEarlyAfter16Min.continuousFocusResetElapsedMs).toBe(longBreakDone.elapsedFocusMs);

    // Se configurar etapa única >= 60 min, orientação já recomenda pausa longa antecipadamente
    const guidanceLongPreset = evaluatePomodoroFatigueGuidance(0, {
      ...prefs,
      preset: "CUSTOM",
      focusMinutes: 90,
      breakMinutes: 10,
    });
    expect(guidanceLongPreset.configuredExceedsThreshold).toBe(true);
    expect(guidanceLongPreset.recommendLongBreak).toBe(true);
  });

  it("formata título da aba para modos Livre, Pomodoro foco, pausa e transição de ciclo", () => {
    const freePrefs = createDefaultFocusPreferences();
    const idleTimer = createIdleTimerState();
    const idlePomodoro = createIdlePomodoroState();
    expect(
      formatFocusDocumentTitle(idleTimer, 0, freePrefs, idlePomodoro, 0, "Crase"),
    ).toBe(DEFAULT_DOCUMENT_TITLE);

    const pomodoroPrefs = applyPomodoroPreset(
      { ...freePrefs, mode: "POMODORO" },
      "25_5",
    );
    const t0 = Date.parse("2026-12-30T16:00:00.000Z");
    const started = startPomodoroFocusCycle(idleTimer, idlePomodoro, t0);
    expect(
      formatFocusDocumentTitle(
        started.timerState,
        5 * 60_000,
        pomodoroPrefs,
        started.pomodoro,
        20 * 60_000,
        "Teoria do Crime",
      ),
    ).toBe("20:00 · Teoria do Crime — AprovaFlow");

    const paused = pauseTimer(started.timerState, t0 + 5 * 60_000);
    expect(
      formatFocusDocumentTitle(
        paused,
        5 * 60_000,
        pomodoroPrefs,
        started.pomodoro,
        20 * 60_000,
        "Teoria do Crime",
      ),
    ).toBe("Pausado 20:00 · Teoria do Crime — AprovaFlow");

    const resumed = resumeTimer(paused, t0 + 6 * 60_000);
    const completed = syncPomodoroTick(
      resumed,
      started.pomodoro,
      pomodoroPrefs,
      t0 + 26 * 60_000,
    );
    expect(
      formatFocusDocumentTitle(
        completed.timerState,
        completed.elapsedFocusMs,
        pomodoroPrefs,
        completed.pomodoro,
        0,
        "Teoria do Crime",
      ),
    ).toBe("Pausa pronta · Teoria do Crime — AprovaFlow");

    const onBreak = startPomodoroBreak(
      completed.timerState,
      completed.pomodoro,
      5,
      t0 + 26 * 60_000,
    );
    expect(
      formatFocusDocumentTitle(
        onBreak.timerState,
        completed.elapsedFocusMs,
        pomodoroPrefs,
        onBreak.pomodoro,
        4 * 60_000 + 30_000,
        "Teoria do Crime",
      ),
    ).toBe("Pausa 04:30 · AprovaFlow");
  });
});
