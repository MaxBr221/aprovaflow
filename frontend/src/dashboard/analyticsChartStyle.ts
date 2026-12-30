export type ChartStyleOption = "bar" | "line" | "area" | "composed";

export const CHART_STYLE_OPTIONS: ReadonlyArray<{
  value: ChartStyleOption;
  label: string;
}> = [
  { value: "bar", label: "Barras" },
  { value: "line", label: "Linha" },
  { value: "area", label: "Área" },
  { value: "composed", label: "Combinado" },
];

const CHART_STYLE_STORAGE_KEY = "aprovaflow.analyticsChartStyle";

export function loadSavedChartStyle(): ChartStyleOption {
  try {
    const raw = localStorage.getItem(CHART_STYLE_STORAGE_KEY);
    if (raw === "bar" || raw === "line" || raw === "area" || raw === "composed") {
      return raw;
    }
    return "bar";
  } catch {
    return "bar";
  }
}

export function saveChartStyle(style: ChartStyleOption): void {
  try {
    localStorage.setItem(CHART_STYLE_STORAGE_KEY, style);
  } catch {
    // Ignora falhas de acesso ao storage em ambientes restritos.
  }
}
