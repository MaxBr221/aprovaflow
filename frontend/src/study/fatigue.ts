import type { FatigueLevel, FatigueThermometer } from "@/study/types";

export interface FatigueLevelMeta {
  label: string;
  badgeClass: string;
  bannerClass: string;
}

export const FATIGUE_LEVEL_METADATA: Record<FatigueLevel, FatigueLevelMeta> = {
  INSUFFICIENT_DATA: {
    label: "Dados insuficientes",
    badgeClass: "border-border bg-muted text-muted-foreground",
    bannerClass: "border-border bg-muted/20",
  },
  NORMAL: {
    label: "Estável",
    badgeClass: "border-emerald-500/30 bg-emerald-500/15 text-emerald-700 dark:text-emerald-300",
    bannerClass: "border-emerald-500/30 bg-emerald-500/5",
  },
  ATTENTION: {
    label: "Atenção",
    badgeClass: "border-amber-500/40 bg-amber-500/15 text-amber-800 dark:text-amber-300",
    bannerClass: "border-amber-500/40 bg-amber-500/10",
  },
  HIGH_FATIGUE: {
    label: "Fadiga alta",
    badgeClass: "border-red-500/40 bg-red-500/15 text-red-700 dark:text-red-300",
    bannerClass: "border-red-500/40 bg-red-500/10",
  },
};

export const EMPTY_FATIGUE_THERMOMETER: FatigueThermometer = {
  level: "INSUFFICIENT_DATA",
  alertTriggered: false,
  thresholdMinutes: 60,
  maxContinuousMinutes: 0,
  baselineQuestionsAttempted: 0,
  baselineAccuracyRate: null,
  prolongedQuestionsAttempted: 0,
  prolongedAccuracyRate: null,
  accuracyDropPoints: null,
  message:
    "Registre sessões com questões antes e após 60 minutos contínuos para calibrar o termômetro de fadiga.",
};

export function formatOneDecimalPtBr(value: number): string {
  return value.toFixed(1).replace(".", ",");
}

export function formatAccuracyOrDash(value: number | null): string {
  return value === null ? "—" : `${formatOneDecimalPtBr(value)}%`;
}

export function formatDropPoints(dropPoints: number | null): string {
  if (dropPoints === null) {
    return "—";
  }
  if (dropPoints > 0) {
    return `-${formatOneDecimalPtBr(dropPoints)} p.p.`;
  }
  if (dropPoints < 0) {
    return `+${formatOneDecimalPtBr(Math.abs(dropPoints))} p.p.`;
  }
  return "0,0 p.p.";
}
