import { Plus } from "lucide-react";
import { useEffect, useState, type FormEvent } from "react";
import { Link } from "react-router-dom";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";
import type { FlashcardType, SaveTopicErrorNotePayload } from "@/study/errorNotesApi";
import { hasClozeMarker } from "@/study/flashcardSm2";

export interface FlashcardInitialDraft {
  summary?: string;
  details?: string | null;
  answer?: string | null;
  questionUrl?: string | null;
}

interface FlashcardFieldsFormProps {
  isPro: boolean;
  busy?: boolean;
  disabled?: boolean;
  submitLabel?: string;
  initialDraft?: FlashcardInitialDraft | null;
  onValidationError: (message: string | null) => void;
  onSubmit: (payload: SaveTopicErrorNotePayload) => Promise<boolean>;
}

export function FlashcardFieldsForm({
  isPro,
  busy = false,
  disabled = false,
  submitLabel = "Adicionar anotação",
  initialDraft = null,
  onValidationError,
  onSubmit,
}: FlashcardFieldsFormProps) {
  const [summaryInput, setSummaryInput] = useState(() => initialDraft?.summary ?? "");
  const [detailsInput, setDetailsInput] = useState(() => initialDraft?.details ?? "");
  const [extrasOpen, setExtrasOpen] = useState(
    () => Boolean(initialDraft?.answer || initialDraft?.questionUrl),
  );
  const [cardType, setCardType] = useState<FlashcardType>("BASIC");
  const [answerInput, setAnswerInput] = useState(() => initialDraft?.answer ?? "");
  const [questionUrlInput, setQuestionUrlInput] = useState(() => initialDraft?.questionUrl ?? "");

  useEffect(() => {
    if (!initialDraft) {
      return;
    }
    setSummaryInput(initialDraft.summary ?? "");
    setDetailsInput(initialDraft.details ?? "");
    setAnswerInput(initialDraft.answer ?? "");
    setQuestionUrlInput(initialDraft.questionUrl ?? "");
    setCardType("BASIC");
    if (initialDraft.answer || initialDraft.questionUrl) {
      setExtrasOpen(true);
    }
  }, [initialDraft]);

  async function handleFormSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const trimmedSummary = summaryInput.trim();
    if (!trimmedSummary) {
      onValidationError("Informe a pergunta ou resumo do erro antes de salvar.");
      return;
    }
    if (cardType === "CLOZE" && !hasClozeMarker(trimmedSummary)) {
      onValidationError("Para Lacuna (Cloze), marque o trecho oculto entre {{...}}.");
      return;
    }

    onValidationError(null);
    const saved = await onSubmit({
      summary: trimmedSummary,
      details: detailsInput.trim() || null,
      questionUrl: questionUrlInput.trim() || null,
      cardType,
      answer: answerInput.trim() || null,
    });

    if (saved) {
      setSummaryInput("");
      setDetailsInput("");
      setAnswerInput("");
      setQuestionUrlInput("");
      setCardType("BASIC");
    }
  }

  return (
    <form onSubmit={(e) => void handleFormSubmit(e)} className="space-y-2">
      <div className="grid gap-2 sm:grid-cols-2">
        <input
          aria-label="Pergunta ou resumo do erro (frente do flashcard)"
          type="text"
          maxLength={600}
          placeholder={
            cardType === "CLOZE"
              ? "Ex: Prazo do MS é de {{120 dias}}."
              : "Pergunta / Frente (ex: Pegadinha que errei)"
          }
          value={summaryInput}
          disabled={busy || disabled}
          onChange={(e) => setSummaryInput(e.target.value)}
          className="h-8 rounded-md border border-input bg-background px-2.5 text-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50 disabled:opacity-60"
        />
        <input
          aria-label="Detalhes do erro e explicação (verso do flashcard, opcional)"
          type="text"
          maxLength={2000}
          placeholder="Explicação ou artigo da lei / Verso (opcional)"
          value={detailsInput}
          disabled={busy || disabled}
          onChange={(e) => setDetailsInput(e.target.value)}
          className="h-8 rounded-md border border-input bg-background px-2.5 text-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50 disabled:opacity-60"
        />
      </div>

      {extrasOpen && (
        <div className="space-y-2 rounded-md border border-border/70 bg-background/60 p-2.5">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div role="group" aria-label="Formato do flashcard" className="inline-flex rounded-md border border-border bg-muted/40 p-0.5">
              <button
                type="button"
                aria-pressed={cardType === "BASIC"}
                onClick={() => setCardType("BASIC")}
                className={cn(
                  "rounded px-2 py-0.5 text-[11px] font-medium transition-colors",
                  cardType === "BASIC"
                    ? "bg-background text-foreground shadow-xs"
                    : "text-muted-foreground hover:text-foreground",
                )}
              >
                Pergunta / Resposta
              </button>
              <button
                type="button"
                aria-pressed={cardType === "CLOZE"}
                disabled={!isPro}
                onClick={() => setCardType("CLOZE")}
                className={cn(
                  "inline-flex items-center gap-1 rounded px-2 py-0.5 text-[11px] font-medium transition-colors disabled:cursor-not-allowed disabled:opacity-60",
                  cardType === "CLOZE"
                    ? "bg-background text-foreground shadow-xs"
                    : "text-muted-foreground hover:text-foreground",
                )}
              >
                <span>Lacuna &#123;&#123;...&#125;&#125;</span>
                {!isPro && (
                  <span className="rounded bg-amber-500/15 px-1 text-[9px] font-semibold text-amber-800 dark:text-amber-300">
                    Pro
                  </span>
                )}
              </button>
            </div>

            {!isPro ? (
              <Link to="/planos" className="text-[11px] font-medium text-primary hover:underline">
                Lacuna para Lei Seca no Pro
              </Link>
            ) : cardType === "CLOZE" ? (
              <button
                type="button"
                onClick={() => setSummaryInput((prev) => (prev ? `${prev} {{lacuna}}` : "{{lacuna}}"))}
                className="text-[11px] font-medium text-primary hover:underline"
              >
                + Inserir &#123;&#123;lacuna&#125;&#125;
              </button>
            ) : null}
          </div>

          <div className="grid gap-2 sm:grid-cols-2">
            <input
              aria-label="Resposta correta / Gabarito (opcional)"
              type="text"
              maxLength={500}
              placeholder="Gabarito curto (ex: Errado / Letra B / 120 dias)"
              value={answerInput}
              disabled={busy || disabled}
              onChange={(e) => setAnswerInput(e.target.value)}
              className="h-8 rounded-md border border-input bg-background px-2.5 text-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50 disabled:opacity-60"
            />
            <input
              aria-label="Link da questão (opcional)"
              type="url"
              maxLength={1000}
              placeholder="Link da questão (https://...)"
              value={questionUrlInput}
              disabled={busy || disabled}
              onChange={(e) => setQuestionUrlInput(e.target.value)}
              className="h-8 rounded-md border border-input bg-background px-2.5 text-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50 disabled:opacity-60"
            />
          </div>
        </div>
      )}

      <div className="flex flex-wrap items-center justify-between gap-2">
        <button
          type="button"
          aria-expanded={extrasOpen}
          onClick={() => setExtrasOpen((prev) => !prev)}
          className="text-[11px] font-medium text-muted-foreground transition-colors hover:text-foreground"
        >
          {extrasOpen ? "− Ocultar extras" : "+ Gabarito, Link e Lacuna"}
        </button>

        <Button
          type="submit"
          size="sm"
          className="h-7 px-2.5 text-xs"
          disabled={busy || disabled}
        >
          <Plus className="size-3.5" aria-hidden="true" />
          {submitLabel}
        </Button>
      </div>
    </form>
  );
}
