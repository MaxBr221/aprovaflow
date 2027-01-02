import { describe, expect, it, vi } from "vitest";
import { initializePopup, type PopupRuntimeDeps } from "./popupController";

function renderPopupMarkup(): Document {
  document.body.innerHTML = `
    <main class="popup-shell">
      <header>
        <h1>AprovaFlow</h1>
        <p id="source-badge" role="status"></p>
      </header>
      <div class="mode-switch" role="group" aria-label="Modo de importação">
        <button id="mode-scoreboard-btn" type="button" aria-pressed="true">Placar (/foco)</button>
        <button id="mode-flashcard-btn" type="button" aria-pressed="false">Capturar Erro</button>
      </div>
      <div id="popup-error" role="alert" hidden></div>
      <div id="popup-success" role="status" hidden></div>
      <form id="import-form">
        <label for="source-select">Plataforma</label>
        <select id="source-select">
          <option value="TEC_CONCURSOS">Tec Concursos</option>
          <option value="QCONCURSOS">Qconcursos</option>
        </select>

        <div id="scoreboard-fields">
          <label for="attempted-input">Questões resolvidas</label>
          <input id="attempted-input" type="number" min="1" step="1" value="0" />

          <label for="correct-input">Acertos</label>
          <input id="correct-input" type="number" min="0" step="1" value="0" />
        </div>

        <div id="flashcard-fields" hidden>
          <label for="flashcard-summary-input">Pergunta / Erro (frente)</label>
          <textarea id="flashcard-summary-input" rows="3"></textarea>

          <label for="flashcard-answer-input">Gabarito (opcional)</label>
          <input id="flashcard-answer-input" type="text" />

          <label for="flashcard-details-input">Comentário / Explicação (opcional)</label>
          <textarea id="flashcard-details-input" rows="2"></textarea>
        </div>

        <label for="app-url-input">URL do AprovaFlow</label>
        <input id="app-url-input" type="url" value="http://localhost:5173" />

        <button id="submit-btn" type="submit">Enviar para o AprovaFlow</button>
      </form>
    </main>
  `;
  return document;
}

describe("popup da extensão (POS-04)", () => {
  it("lê placar da aba ativa no Tec Concursos, permite edição manual, valida e envia para /foco", async () => {
    const doc = renderPopupMarkup();
    const setStorage = vi.fn().mockResolvedValue(undefined);
    const ensurePermission = vi.fn().mockResolvedValue(undefined);
    const dispatch = vi.fn().mockResolvedValue({
      mode: "createdTab",
      targetUrl: "http://localhost:5173/foco?importScoreboard=1",
    });

    const deps: PopupRuntimeDeps = {
      getStoredAppBaseUrl: vi.fn().mockResolvedValue("http://localhost:5173"),
      setStoredAppBaseUrl: setStorage,
      ensureAppOriginPermission: ensurePermission,
      getActiveTab: vi.fn().mockResolvedValue({
        id: 10,
        url: "https://www.tecconcursos.com.br/s/Q777",
      }),
      extractFromTab: vi.fn().mockResolvedValue({
        source: "TEC_CONCURSOS",
        sourceUrl: "https://www.tecconcursos.com.br/s/Q777",
        attempted: 25,
        correct: 18,
      }),
      dispatchToAprovaFlow: dispatch,
    };

    await initializePopup(doc, deps);

    const badge = doc.getElementById("source-badge") as HTMLElement;
    const sourceSelect = doc.getElementById("source-select") as HTMLSelectElement;
    const attemptedInput = doc.getElementById("attempted-input") as HTMLInputElement;
    const correctInput = doc.getElementById("correct-input") as HTMLInputElement;
    const form = doc.getElementById("import-form") as HTMLFormElement;

    expect(badge.textContent).toMatch(/tec concursos/i);
    expect(sourceSelect.value).toBe("TEC_CONCURSOS");
    expect(attemptedInput.value).toBe("25");
    expect(correctInput.value).toBe("18");

    // Usuário tenta informar acertos > resolvidas -> bloqueia com alerta
    correctInput.value = "30";
    form.dispatchEvent(new Event("submit", { cancelable: true }));
    await Promise.resolve();

    const errorEl = doc.getElementById("popup-error") as HTMLElement;
    expect(errorEl.hidden).toBe(false);
    expect(errorEl.textContent).toMatch(/acertos não pode ser maior/i);
    expect(dispatch).not.toHaveBeenCalled();

    // Corrige manualmente e ajusta para 20 acertos -> persiste URL e envia
    correctInput.value = "20";
    const appUrlInput = doc.getElementById("app-url-input") as HTMLInputElement;
    appUrlInput.value = "http://127.0.0.1:5173/";
    form.dispatchEvent(new Event("submit", { cancelable: true }));

    await vi.waitFor(() => {
      expect(dispatch).toHaveBeenCalledWith(
        {
          source: "TEC_CONCURSOS",
          attempted: 25,
          correct: 20,
          sourceUrl: "https://www.tecconcursos.com.br/s/Q777",
        },
        "http://127.0.0.1:5173",
      );
    });
    expect(setStorage).toHaveBeenCalledWith("http://127.0.0.1:5173");
    expect(ensurePermission).toHaveBeenCalledWith("http://127.0.0.1:5173");
    const successEl = doc.getElementById("popup-success") as HTMLElement;
    expect(successEl.hidden).toBe(false);
    expect(successEl.textContent).toMatch(/enviado/i);
  });

  it("permite preenchimento manual quando a aba ativa não é Tec/QC ou não possui placar legível", async () => {
    const doc = renderPopupMarkup();
    const deps: PopupRuntimeDeps = {
      getStoredAppBaseUrl: vi.fn().mockResolvedValue(null),
      setStoredAppBaseUrl: vi.fn().mockResolvedValue(undefined),
      getActiveTab: vi.fn().mockResolvedValue({
        id: 11,
        url: "https://www.qconcursos.com/",
      }),
      extractFromTab: vi.fn().mockResolvedValue(null),
      dispatchToAprovaFlow: vi.fn().mockResolvedValue({
        mode: "postMessage",
        targetUrl: "http://localhost:5173/foco",
      }),
    };

    await initializePopup(doc, deps);

    const badge = doc.getElementById("source-badge") as HTMLElement;
    const sourceSelect = doc.getElementById("source-select") as HTMLSelectElement;
    expect(sourceSelect.value).toBe("QCONCURSOS");
    expect(badge.textContent).toMatch(/digite o placar|preenchimento manual/i);
  });

  it("alterna para modo Capturar Erro, lê questão da aba ativa e envia para /revisoes", async () => {
    const doc = renderPopupMarkup();
    const dispatchScoreboard = vi.fn();
    const dispatchFlashcard = vi.fn().mockResolvedValue({
      mode: "createdTab",
      targetUrl: "http://localhost:5173/revisoes?importFlashcard=1",
    });

    const deps: PopupRuntimeDeps = {
      getStoredAppBaseUrl: vi.fn().mockResolvedValue("http://localhost:5173"),
      setStoredAppBaseUrl: vi.fn().mockResolvedValue(undefined),
      getActiveTab: vi.fn().mockResolvedValue({
        id: 22,
        url: "https://www.tecconcursos.com.br/s/Q500",
      }),
      extractFromTab: vi.fn().mockResolvedValue(null),
      extractQuestionFromTab: vi.fn().mockResolvedValue({
        source: "TEC_CONCURSOS",
        sourceUrl: "https://www.tecconcursos.com.br/s/Q500",
        summary: "A descentralização por outorga transfere titularidade e execução do serviço.",
        answer: "Certo",
        details: "Outorga ocorre por lei; delegação por contrato ou ato.",
      }),
      dispatchToAprovaFlow: dispatchScoreboard,
      dispatchFlashcardToAprovaFlow: dispatchFlashcard,
    };

    await initializePopup(doc, deps);

    const flashcardBtn = doc.getElementById("mode-flashcard-btn") as HTMLButtonElement;
    flashcardBtn.click();

    await vi.waitFor(() => {
      const summaryInput = doc.getElementById("flashcard-summary-input") as HTMLTextAreaElement;
      expect(summaryInput.value).toContain("descentralização por outorga");
    });

    const answerInput = doc.getElementById("flashcard-answer-input") as HTMLInputElement;
    expect(answerInput.value).toBe("Certo");

    const form = doc.getElementById("import-form") as HTMLFormElement;
    form.dispatchEvent(new Event("submit", { cancelable: true }));

    await vi.waitFor(() => {
      expect(dispatchFlashcard).toHaveBeenCalledWith(
        {
          source: "TEC_CONCURSOS",
          sourceUrl: "https://www.tecconcursos.com.br/s/Q500",
          summary: "A descentralização por outorga transfere titularidade e execução do serviço.",
          answer: "Certo",
          details: "Outorga ocorre por lei; delegação por contrato ou ato.",
        },
        "http://localhost:5173",
      );
    });
    expect(dispatchScoreboard).not.toHaveBeenCalled();
  });
});
