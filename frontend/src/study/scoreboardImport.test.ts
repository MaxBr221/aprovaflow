import { describe, expect, it } from "vitest";
import {
  findMatchingTopicLocation,
  parseImportedScoreboardFromSearch,
  parseImportedScoreboardMessage,
} from "./scoreboardImport";

describe("scoreboardImport (POS-04)", () => {
  it("faz parsing seguro dos parâmetros de URL e rejeita placares inválidos ou URLs inseguras", () => {
    expect(
      parseImportedScoreboardFromSearch(
        "?importScoreboard=1&source=TEC_CONCURSOS&attempted=25&correct=18&sourceUrl=https%3A%2F%2Fwww.tecconcursos.com.br%2Fs%2FQ777",
      ),
    ).toEqual({
      source: "TEC_CONCURSOS",
      attempted: 25,
      correct: 18,
      sourceUrl: "https://www.tecconcursos.com.br/s/Q777",
    });

    // URL javascript é descartada mantendo placar válido
    expect(
      parseImportedScoreboardFromSearch(
        "?importScoreboard=1&source=QCONCURSOS&attempted=10&correct=7&sourceUrl=javascript%3Aalert(1)",
      ),
    ).toEqual({
      source: "QCONCURSOS",
      attempted: 10,
      correct: 7,
      sourceUrl: null,
    });

    // acertos > resolvidas -> rejeita
    expect(
      parseImportedScoreboardFromSearch(
        "?importScoreboard=1&source=TEC_CONCURSOS&attempted=5&correct=8",
      ),
    ).toBeNull();

    // sem flag importScoreboard -> null
    expect(parseImportedScoreboardFromSearch("?topicId=top-1")).toBeNull();
  });

  it("valida eventos window.postMessage e casa tópico pela externalQuestionsUrl normalizada", () => {
    expect(
      parseImportedScoreboardMessage({
        type: "APROVAFLOW_IMPORT_SCOREBOARD",
        payload: {
          source: "QCONCURSOS",
          attempted: 30,
          correct: 21,
          sourceUrl: "https://www.qconcursos.com/questoes?notebook=12",
        },
      }),
    ).toEqual({
      source: "QCONCURSOS",
      attempted: 30,
      correct: 21,
      sourceUrl: "https://www.qconcursos.com/questoes?notebook=12",
    });

    expect(parseImportedScoreboardMessage({ type: "OTHER_EVENT" })).toBeNull();
    expect(
      parseImportedScoreboardMessage({
        type: "APROVAFLOW_IMPORT_SCOREBOARD",
        payload: { source: "TEC_CONCURSOS", attempted: 10, correct: 15 },
      }),
    ).toBeNull();

    expect(
      findMatchingTopicLocation("https://www.tecconcursos.com.br/s/Q777/#q5", [
        {
          planId: "plan-1",
          subjectId: "sub-1",
          topicId: "top-1",
          externalQuestionsUrl: "https://www.tecconcursos.com.br/s/Q111",
        },
        {
          planId: "plan-1",
          subjectId: "sub-2",
          topicId: "top-2",
          externalQuestionsUrl: "https://www.tecconcursos.com.br/s/Q777",
        },
      ]),
    ).toEqual({ planId: "plan-1", subjectId: "sub-2", topicId: "top-2" });
  });
});
