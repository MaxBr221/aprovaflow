import {
  DEFAULT_APP_BASE_URL,
  normalizeAppBaseUrl,
  sanitizeHttpUrl,
  validateScoreboardInput,
} from "./bridge";
import { detectSupportedSource } from "./parsers";
import type {
  ExtractedScoreboard,
  ImportDispatchResult,
  ScoreboardImportPayload,
  ScoreboardSource,
} from "./types";

const SOURCE_LABELS: Record<ScoreboardSource, string> = {
  TEC_CONCURSOS: "Tec Concursos",
  QCONCURSOS: "Qconcursos",
};

export interface PopupRuntimeDeps {
  getStoredAppBaseUrl(): Promise<string | null>;
  setStoredAppBaseUrl(url: string): Promise<void>;
  getActiveTab(): Promise<{ id?: number; url?: string } | null>;
  extractFromTab(tabId: number): Promise<ExtractedScoreboard | null>;
  dispatchToAprovaFlow(
    payload: ScoreboardImportPayload,
    appBaseUrl: string,
  ): Promise<ImportDispatchResult>;
}

export async function initializePopup(
  doc: Document,
  deps: PopupRuntimeDeps,
): Promise<void> {
  const sourceBadge = requireElement<HTMLElement>(doc, "#source-badge");
  const errorBox = requireElement<HTMLElement>(doc, "#popup-error");
  const successBox = requireElement<HTMLElement>(doc, "#popup-success");
  const form = requireElement<HTMLFormElement>(doc, "#import-form");
  const sourceSelect = requireElement<HTMLSelectElement>(doc, "#source-select");
  const attemptedInput = requireElement<HTMLInputElement>(doc, "#attempted-input");
  const correctInput = requireElement<HTMLInputElement>(doc, "#correct-input");
  const appUrlInput = requireElement<HTMLInputElement>(doc, "#app-url-input");
  const submitBtn = requireElement<HTMLButtonElement>(doc, "#submit-btn");

  const storedUrl = await deps.getStoredAppBaseUrl();
  const initialAppUrl =
    (storedUrl ? normalizeAppBaseUrl(storedUrl) : null) ?? DEFAULT_APP_BASE_URL;
  appUrlInput.value = initialAppUrl;

  const activeTab = await deps.getActiveTab();
  const detectedSource = activeTab?.url ? detectSupportedSource(activeTab.url) : null;
  let capturedSourceUrl: string | null = detectedSource ? sanitizeHttpUrl(activeTab?.url) : null;

  if (detectedSource) {
    sourceSelect.value = detectedSource;
    let extracted: ExtractedScoreboard | null = null;
    if (activeTab?.id !== undefined) {
      try {
        extracted = await deps.extractFromTab(activeTab.id);
      } catch {
        extracted = null;
      }
    }

    if (extracted) {
      attemptedInput.value = String(extracted.attempted);
      correctInput.value = String(extracted.correct);
      capturedSourceUrl = sanitizeHttpUrl(extracted.sourceUrl) ?? capturedSourceUrl;
      sourceBadge.textContent = `${SOURCE_LABELS[detectedSource]} detectado — placar lido automaticamente.`;
    } else {
      sourceBadge.textContent = `${SOURCE_LABELS[detectedSource]} — digite o placar para preenchimento manual.`;
    }
  } else {
    sourceBadge.textContent =
      "Aba atual fora do Tec/QC — preenchimento manual disponível.";
  }

  form.addEventListener("submit", (event) => {
    event.preventDefault();
    void handleSubmit();
  });

  async function handleSubmit(): Promise<void> {
    errorBox.hidden = true;
    errorBox.textContent = "";
    successBox.hidden = true;
    successBox.textContent = "";

    const normalizedUrl = normalizeAppBaseUrl(appUrlInput.value);
    if (!normalizedUrl) {
      errorBox.textContent =
        "Informe uma URL válida (http:// ou https://) para o AprovaFlow.";
      errorBox.hidden = false;
      return;
    }

    const attempted = Number(attemptedInput.value.trim());
    const correct = Number(correctInput.value.trim());
    const selectedSource =
      sourceSelect.value === "QCONCURSOS" ? "QCONCURSOS" : "TEC_CONCURSOS";

    const validation = validateScoreboardInput({
      source: selectedSource,
      attempted,
      correct,
      sourceUrl: capturedSourceUrl,
    });
    if (!validation.ok) {
      errorBox.textContent = validation.error;
      errorBox.hidden = false;
      return;
    }

    submitBtn.disabled = true;
    try {
      await deps.setStoredAppBaseUrl(normalizedUrl);
      const dispatchResult = await deps.dispatchToAprovaFlow(
        validation.payload,
        normalizedUrl,
      );
      successBox.textContent =
        dispatchResult.mode === "postMessage"
          ? "Placar enviado para a aba /foco ativa."
          : "Placar enviado para /foco no AprovaFlow.";
      successBox.hidden = false;
    } catch {
      errorBox.textContent =
        "Não foi possível enviar o placar para o AprovaFlow.";
      errorBox.hidden = false;
    } finally {
      submitBtn.disabled = false;
    }
  }
}

function requireElement<T extends HTMLElement>(doc: Document, selector: string): T {
  const element = doc.querySelector<T>(selector);
  if (!element) {
    throw new Error(`Elemento obrigatório ausente no popup: ${selector}`);
  }
  return element;
}
