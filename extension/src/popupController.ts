import {
  DEFAULT_APP_BASE_URL,
  normalizeAppBaseUrl,
  sanitizeHttpUrl,
  validateFlashcardInput,
  validateScoreboardInput,
} from "./bridge";
import { detectSupportedSource } from "./parsers";
import type {
  ExtractedQuestionDraft,
  ExtractedScoreboard,
  FlashcardImportPayload,
  ImportDispatchResult,
  ScoreboardImportPayload,
  ScoreboardSource,
} from "./types";

const SOURCE_LABELS: Record<ScoreboardSource, string> = {
  TEC_CONCURSOS: "Tec Concursos",
  QCONCURSOS: "Qconcursos",
};

type PopupMode = "scoreboard" | "flashcard";

export interface PopupRuntimeDeps {
  getStoredAppBaseUrl(): Promise<string | null>;
  setStoredAppBaseUrl(url: string): Promise<void>;
  getActiveTab(): Promise<{ id?: number; url?: string } | null>;
  extractFromTab(tabId: number): Promise<ExtractedScoreboard | null>;
  extractQuestionFromTab?(tabId: number): Promise<ExtractedQuestionDraft | null>;
  dispatchToAprovaFlow(
    payload: ScoreboardImportPayload,
    appBaseUrl: string,
  ): Promise<ImportDispatchResult>;
  dispatchFlashcardToAprovaFlow?(
    payload: FlashcardImportPayload,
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

  const scoreboardBtn = doc.querySelector<HTMLButtonElement>("#mode-scoreboard-btn");
  const flashcardBtn = doc.querySelector<HTMLButtonElement>("#mode-flashcard-btn");
  const scoreboardFields = doc.querySelector<HTMLElement>("#scoreboard-fields");
  const flashcardFields = doc.querySelector<HTMLElement>("#flashcard-fields");
  const flashcardSummaryInput = doc.querySelector<HTMLTextAreaElement>("#flashcard-summary-input");
  const flashcardAnswerInput = doc.querySelector<HTMLInputElement>("#flashcard-answer-input");
  const flashcardDetailsInput = doc.querySelector<HTMLTextAreaElement>("#flashcard-details-input");

  const storedUrl = await deps.getStoredAppBaseUrl();
  const initialAppUrl =
    (storedUrl ? normalizeAppBaseUrl(storedUrl) : null) ?? DEFAULT_APP_BASE_URL;
  appUrlInput.value = initialAppUrl;

  const activeTab = await deps.getActiveTab();
  const detectedSource = activeTab?.url ? detectSupportedSource(activeTab.url) : null;
  let capturedSourceUrl: string | null = detectedSource ? sanitizeHttpUrl(activeTab?.url) : null;
  let currentMode: PopupMode = "scoreboard";
  let questionLoaded = false;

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

  async function ensureQuestionLoaded(): Promise<void> {
    if (questionLoaded) {
      return;
    }
    questionLoaded = true;
    if (!detectedSource || activeTab?.id === undefined || !deps.extractQuestionFromTab) {
      return;
    }
    try {
      const question = await deps.extractQuestionFromTab(activeTab.id);
      if (!question) {
        return;
      }
      if (flashcardSummaryInput && !flashcardSummaryInput.value.trim()) {
        flashcardSummaryInput.value = question.summary;
      }
      if (flashcardAnswerInput && !flashcardAnswerInput.value.trim() && question.answer) {
        flashcardAnswerInput.value = question.answer;
      }
      if (flashcardDetailsInput && !flashcardDetailsInput.value.trim() && question.details) {
        flashcardDetailsInput.value = question.details;
      }
      capturedSourceUrl = sanitizeHttpUrl(question.sourceUrl) ?? capturedSourceUrl;
      sourceBadge.textContent = `${SOURCE_LABELS[detectedSource]} — questão capturada automaticamente.`;
    } catch {
      // Usuário pode digitar ou colar manualmente caso o DOM da questão não seja legível.
    }
  }

  function applyMode(nextMode: PopupMode): void {
    currentMode = nextMode;
    errorBox.hidden = true;
    successBox.hidden = true;
    scoreboardBtn?.setAttribute("aria-pressed", String(nextMode === "scoreboard"));
    flashcardBtn?.setAttribute("aria-pressed", String(nextMode === "flashcard"));
    if (scoreboardFields) {
      scoreboardFields.hidden = nextMode !== "scoreboard";
    }
    if (flashcardFields) {
      flashcardFields.hidden = nextMode !== "flashcard";
    }
    submitBtn.textContent =
      nextMode === "scoreboard"
        ? "Enviar para o AprovaFlow"
        : "Enviar flashcard para /revisoes";
    if (nextMode === "flashcard") {
      void ensureQuestionLoaded();
    }
  }

  scoreboardBtn?.addEventListener("click", () => applyMode("scoreboard"));
  flashcardBtn?.addEventListener("click", () => applyMode("flashcard"));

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

    const selectedSource =
      sourceSelect.value === "QCONCURSOS" ? "QCONCURSOS" : "TEC_CONCURSOS";

    if (currentMode === "flashcard") {
      const validation = validateFlashcardInput({
        source: selectedSource,
        summary: flashcardSummaryInput?.value ?? "",
        answer: flashcardAnswerInput?.value ?? null,
        details: flashcardDetailsInput?.value ?? null,
        sourceUrl: capturedSourceUrl,
      });
      if (!validation.ok) {
        errorBox.textContent = validation.error;
        errorBox.hidden = false;
        return;
      }
      if (!deps.dispatchFlashcardToAprovaFlow) {
        errorBox.textContent = "Envio de flashcard não disponível neste contexto.";
        errorBox.hidden = false;
        return;
      }

      submitBtn.disabled = true;
      try {
        await deps.setStoredAppBaseUrl(normalizedUrl);
        const dispatchResult = await deps.dispatchFlashcardToAprovaFlow(
          validation.payload,
          normalizedUrl,
        );
        successBox.textContent =
          dispatchResult.mode === "postMessage"
            ? "Flashcard enviado para a aba /revisoes ativa."
            : "Flashcard enviado para /revisoes no AprovaFlow.";
        successBox.hidden = false;
      } catch {
        errorBox.textContent =
          "Não foi possível enviar o flashcard para o AprovaFlow.";
        errorBox.hidden = false;
      } finally {
        submitBtn.disabled = false;
      }
      return;
    }

    const attempted = Number(attemptedInput.value.trim());
    const correct = Number(correctInput.value.trim());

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
