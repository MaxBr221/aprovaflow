import { describe, expect, it } from "vitest";
import { detectSupportedSource, extractScoreboardFromDocument } from "./parsers";

function parseHtml(html: string): Document {
  return new DOMParser().parseFromString(html, "text/html");
}

describe("parsers de placar (POS-04)", () => {
  it("identifica domínios suportados de Tec Concursos e Qconcursos", () => {
    expect(detectSupportedSource("https://www.tecconcursos.com.br/s/Q777")).toBe(
      "TEC_CONCURSOS",
    );
    expect(detectSupportedSource("https://tecconcursos.com.br/questoes/cadernos/123")).toBe(
      "TEC_CONCURSOS",
    );
    expect(detectSupportedSource("https://www.qconcursos.com/questoes-de-concursos/questoes")).toBe(
      "QCONCURSOS",
    );
    expect(detectSupportedSource("https://qconcursos.com/simulados/45")).toBe(
      "QCONCURSOS",
    );
    expect(detectSupportedSource("https://example.com/questoes")).toBeNull();
    expect(detectSupportedSource("javascript:alert(1)")).toBeNull();
  });

  it("extrai placar estruturado e por acertos+erros em páginas do Tec Concursos", () => {
    const structuredDoc = parseHtml(`
      <main>
        <div class="placar-sessao">
          <span data-testid="tec-acertos">18</span>
          <span data-testid="tec-erros">7</span>
          <span data-testid="tec-resolvidas">25</span>
        </div>
      </main>
    `);

    expect(
      extractScoreboardFromDocument(structuredDoc, "https://www.tecconcursos.com.br/s/Q777"),
    ).toEqual({
      source: "TEC_CONCURSOS",
      sourceUrl: "https://www.tecconcursos.com.br/s/Q777",
      attempted: 25,
      correct: 18,
    });

    const computedTotalDoc = parseHtml(`
      <section>
        <p>Resumo da sessão: Acertos: 14 | Erros: 6</p>
      </section>
    `);

    expect(
      extractScoreboardFromDocument(computedTotalDoc, "https://www.tecconcursos.com.br/cadernos/99"),
    ).toEqual({
      source: "TEC_CONCURSOS",
      sourceUrl: "https://www.tecconcursos.com.br/cadernos/99",
      attempted: 20,
      correct: 14,
    });
  });

  it("extrai placar estruturado e com fallback textual em páginas do Qconcursos", () => {
    const structuredQc = parseHtml(`
      <section class="qc-performance-summary">
        <span class="qc-stats-correct">21 acertos</span>
        <span class="qc-stats-wrong">9 erros</span>
        <span class="qc-stats-total">30 resolvidas</span>
      </section>
    `);

    expect(
      extractScoreboardFromDocument(structuredQc, "https://www.qconcursos.com/questoes?notebook=12"),
    ).toEqual({
      source: "QCONCURSOS",
      sourceUrl: "https://www.qconcursos.com/questoes?notebook=12",
      attempted: 30,
      correct: 21,
    });

    const fallbackQc = parseHtml(`
      <main>
        <div>Desempenho atual — Questões resolvidas: 40 • Acertos: 32 • Erros: 8</div>
      </main>
    `);

    expect(
      extractScoreboardFromDocument(fallbackQc, "https://www.qconcursos.com/simulados/8"),
    ).toEqual({
      source: "QCONCURSOS",
      sourceUrl: "https://www.qconcursos.com/simulados/8",
      attempted: 40,
      correct: 32,
    });
  });

  it("retorna null para páginas sem placar consistente, domínio não suportado ou acertos > resolvidas", () => {
    const emptyDoc = parseHtml("<main><h1>Lista de editais</h1></main>");
    expect(
      extractScoreboardFromDocument(emptyDoc, "https://www.tecconcursos.com.br/"),
    ).toBeNull();

    const inconsistentDoc = parseHtml(`
      <div class="placar-sessao">
        <span data-testid="tec-acertos">15</span>
        <span data-testid="tec-resolvidas">10</span>
      </div>
    `);
    expect(
      extractScoreboardFromDocument(inconsistentDoc, "https://www.tecconcursos.com.br/s/Q1"),
    ).toBeNull();

    expect(
      extractScoreboardFromDocument(parseHtml("<div>Acertos: 10 Erros: 2</div>"), "https://evil.test/"),
    ).toBeNull();
  });
});
