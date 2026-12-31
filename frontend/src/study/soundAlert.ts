import type { PomodoroCycleEvent } from "./pomodoro";

interface BrowserAudioWindow extends Window {
  AudioContext?: typeof AudioContext;
  webkitAudioContext?: typeof AudioContext;
}

export function playCycleAlertSound(kind: PomodoroCycleEvent): void {
  try {
    const win = window as BrowserAudioWindow;
    const AudioCtx = win.AudioContext ?? win.webkitAudioContext;
    if (!AudioCtx) {
      return;
    }

    const ctx = new AudioCtx();
    const frequencies =
      kind === "focus_completed" ? [880, 1046.5] : [659.25, 880];
    const start = ctx.currentTime;

    frequencies.forEach((freq, idx) => {
      const osc = ctx.createOscillator();
      const gain = ctx.createGain();
      osc.type = "sine";
      osc.frequency.setValueAtTime(freq, start + idx * 0.16);
      gain.gain.setValueAtTime(0.0001, start + idx * 0.16);
      gain.gain.exponentialRampToValueAtTime(0.14, start + idx * 0.16 + 0.02);
      gain.gain.exponentialRampToValueAtTime(0.0001, start + idx * 0.16 + 0.14);
      osc.connect(gain);
      gain.connect(ctx.destination);
      osc.start(start + idx * 0.16);
      osc.stop(start + idx * 0.16 + 0.15);
    });

    window.setTimeout(() => {
      void ctx.close?.().catch(() => {});
    }, 500);
  } catch {
    // Fail-safe quando áudio é bloqueado ou indisponível no ambiente.
  }
}
