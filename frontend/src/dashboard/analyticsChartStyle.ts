export type ChartStyleOption = "bar" | "line" | "area" | "composed";
export type DistributionChartStyle = "pie" | "donut" | "horizontalBar" | "bar" | "radar";
export type HistogramChartStyle = "histogram" | "percentageBar" | "line" | "area";
export type AnalyticsViewTab =
  | "evolution"
  | "timeline"
  | "studyType"
  | "subjects"
  | "histogram"
  | "calendar";

export interface ChartStyleOptionItem<T extends string> {
  value: T;
  label: string;
}

export const CHART_STYLE_OPTIONS: ReadonlyArray<ChartStyleOptionItem<ChartStyleOption>> = [
  { value: "bar", label: "Barras" },
  { value: "line", label: "Linha" },
  { value: "area", label: "Área" },
  { value: "composed", label: "Combinado" },
];

export const STUDY_TYPE_CHART_STYLE_OPTIONS: ReadonlyArray<
  ChartStyleOptionItem<DistributionChartStyle>
> = [
  { value: "pie", label: "Pizza" },
  { value: "donut", label: "Rosca" },
  { value: "horizontalBar", label: "Barras horizontais" },
  { value: "bar", label: "Barras" },
];

export const SUBJECT_CHART_STYLE_OPTIONS: ReadonlyArray<
  ChartStyleOptionItem<DistributionChartStyle>
> = [
  ...STUDY_TYPE_CHART_STYLE_OPTIONS,
  { value: "radar", label: "Radar" },
];

export const HISTOGRAM_CHART_STYLE_OPTIONS: ReadonlyArray<
  ChartStyleOptionItem<HistogramChartStyle>
> = [
  { value: "histogram", label: "Histograma" },
  { value: "percentageBar", label: "Barras (%)" },
  { value: "line", label: "Linha" },
  { value: "area", label: "Área" },
];

const CHART_STYLE_STORAGE_KEY = "aprovaflow.analyticsChartStyle";
const STUDY_TYPE_STYLE_STORAGE_KEY = "aprovaflow.studyTypeChartStyle";
const SUBJECT_STYLE_STORAGE_KEY = "aprovaflow.subjectChartStyle";
const HISTOGRAM_STYLE_STORAGE_KEY = "aprovaflow.histogramChartStyle";

function loadSavedPreference<T extends string>(
  storageKey: string,
  allowedValues: ReadonlySet<string>,
  fallback: T,
): T {
  try {
    const raw = localStorage.getItem(storageKey);
    if (raw && allowedValues.has(raw)) {
      return raw as T;
    }
    return fallback;
  } catch {
    return fallback;
  }
}

function savePreference(storageKey: string, value: string): void {
  try {
    localStorage.setItem(storageKey, value);
  } catch {
    // Ignora falhas de acesso ao storage em ambientes restritos.
  }
}

const EVOLUTION_ALLOWED = new Set<string>(CHART_STYLE_OPTIONS.map((item) => item.value));
const STUDY_TYPE_ALLOWED = new Set<string>(STUDY_TYPE_CHART_STYLE_OPTIONS.map((item) => item.value));
const SUBJECT_ALLOWED = new Set<string>(SUBJECT_CHART_STYLE_OPTIONS.map((item) => item.value));
const HISTOGRAM_ALLOWED = new Set<string>(HISTOGRAM_CHART_STYLE_OPTIONS.map((item) => item.value));

export function loadSavedChartStyle(): ChartStyleOption {
  return loadSavedPreference(CHART_STYLE_STORAGE_KEY, EVOLUTION_ALLOWED, "bar");
}

export function saveChartStyle(style: ChartStyleOption): void {
  savePreference(CHART_STYLE_STORAGE_KEY, style);
}

export function loadSavedStudyTypeChartStyle(): DistributionChartStyle {
  return loadSavedPreference(STUDY_TYPE_STYLE_STORAGE_KEY, STUDY_TYPE_ALLOWED, "pie");
}

export function saveStudyTypeChartStyle(style: DistributionChartStyle): void {
  savePreference(STUDY_TYPE_STYLE_STORAGE_KEY, style);
}

export function loadSavedSubjectChartStyle(): DistributionChartStyle {
  return loadSavedPreference(SUBJECT_STYLE_STORAGE_KEY, SUBJECT_ALLOWED, "pie");
}

export function saveSubjectChartStyle(style: DistributionChartStyle): void {
  savePreference(SUBJECT_STYLE_STORAGE_KEY, style);
}

export function loadSavedHistogramChartStyle(): HistogramChartStyle {
  return loadSavedPreference(HISTOGRAM_STYLE_STORAGE_KEY, HISTOGRAM_ALLOWED, "histogram");
}

export function saveHistogramChartStyle(style: HistogramChartStyle): void {
  savePreference(HISTOGRAM_STYLE_STORAGE_KEY, style);
}

export const SHARED_CHART_TOOLTIP_STYLE = {
  backgroundColor: "var(--popover)",
  borderColor: "var(--border)",
  color: "var(--popover-foreground)",
  borderRadius: "0.5rem",
  fontSize: "12px",
} as const;
