import { describe, expect, it } from "vitest";
import {
  APROVAFLOW_IMPORT_FLASHCARD_MESSAGE_TYPE,
  parseImportedFlashcardFromSearch,
  parseImportedFlashcardMessage,
} from "./flashcardImport";

describe("flashcardImport", () => {
  it("faz parsing seguro dos parâmetros ?importFlashcard=1 e descarta URLs inseguras", () => {
    expect(
      parseImportedFlashcardFromSearch(
        "?importFlashcard=1&source=TEC_CONCURSOS&summary=Prazo+do+MS%3F&answer=120+dias&details=Lei+12.016&sourceUrl=https%3A%2F%2Fwww.tecconcursos.com.br%2Fs%2FQ888",
      ),
    ).toEqual({
      source: "TEC_CONCURSOS",
      summary: "Prazo do MS?",
      answer: "120 dias",
      details: "Lei 12.016",
      sourceUrl: "https://www.tecconcursos.com.br/s/Q888",
    });

    expect(
      parseImportedFlashcardFromSearch(
        "?importFlashcard=1&source=QCONCURSOS&summary=Regra+geral&sourceUrl=javascript%3Aalert(1)",
      ),
    ).toEqual({
      source: "QCONCURSOS",
      summary: "Regra geral",
      answer: null,
      details: null,
      sourceUrl: null,
    });

    expect(parseImportedFlashcardFromSearch("?importFlashcard=1&source=TEC_CONCURSOS")).toBeNull();
    expect(parseImportedFlashcardFromSearch("?dueToday=true")).toBeNull();
  });

  it("valida eventos window.postMessage de flashcard capturado", () => {
    expect(
      parseImportedFlashcardMessage({
        type: APROVAFLOW_IMPORT_FLASHCARD_MESSAGE_TYPE,
        payload: {
          source: "QCONCURSOS",
          summary: "Revogação produz efeitos ex nunc?",
          answer: "Certo",
          details: "Súmula 473 STF.",
          sourceUrl: "https://www.qconcursos.com/questoes/555",
        },
      }),
    ).toEqual({
      source: "QCONCURSOS",
      summary: "Revogação produz efeitos ex nunc?",
      answer: "Certo",
      details: "Súmula 473 STF.",
      sourceUrl: "https://www.qconcursos.com/questoes/555",
    });

    expect(parseImportedFlashcardMessage({ type: "OTHER" })).toBeNull();
    expect(
      parseImportedFlashcardMessage({
        type: APROVAFLOW_IMPORT_FLASHCARD_MESSAGE_TYPE,
        payload: { source: "UNKNOWN", summary: "Texto" },
      }),
    ).toBeNull();
  });
});
