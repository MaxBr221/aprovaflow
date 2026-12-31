import { AlertCircle, CheckCircle2, Crown, Plus, Sparkles, X } from "lucide-react";
import { useEffect, useState } from "react";
import { generateMiniMockExamWithAi } from "@/ai/aiApi";
import { getAiAnalysisBlockState } from "@/ai/aiQuotaHelpers";
import type {
  AiQuotaSummary,
  MiniMockExamBoardStyle,
  MiniMockExamQuestion,
} from "@/ai/types";
import { AiAnalysisQuotaBar } from "@/components/ai/AiAnalysisQuotaBar";
import { Button } from "@/components/ui/button";
import { extractApiErrorMessage } from "@/lib/api";
import { readUserStorage, removeUserStorage, writeUserStorage } from "@/lib/persistedState";
import { cn } from "@/lib/utils";
import { createTopicErrorNote, type TopicErrorNote } from "@/study/errorNotesApi";

export interface MiniSimuladoSubjectOption {
  subjectId: string;
  subjectName: string;
}

interface MiniSimuladoAiModalProps {
  open: boolean;
  userId?: string | null;
  isPro: boolean;
  subjectOptions: MiniSimuladoSubjectOption[];
  aiQuota: AiQuotaSummary | null;
  aiQuotaLoadFailed: boolean;
  startingCheckout: boolean;
  onUpgradeToPro: () => void;
  onQuotaUpdated: () => Promise<void>;
  onClose: () => void;
  onNoteCreated: (createdNote: TopicErrorNote) => void;
}

interface PersistedMiniSimuladoState {
  boardStyle?: MiniMockExamBoardStyle;
  questionCount?: number;
  selectedSubjectId?: string;
  questions?: MiniMockExamQuestion[];
  selectedAnswers?: Record<number, number>;
  savedIndices?: Record<number, boolean>;
}

const MINI_SIMULADO_STORAGE_NAMESPACE = "mini_mock_exam";

export function MiniSimuladoAiModal({
  open,
  userId = null,
  isPro,
  subjectOptions,
  aiQuota,
  aiQuotaLoadFailed,
  startingCheckout,
  onUpgradeToPro,
  onQuotaUpdated,
  onClose,
  onNoteCreated,
}: MiniSimuladoAiModalProps) {
  const initialSaved = readUserStorage<PersistedMiniSimuladoState>(
    MINI_SIMULADO_STORAGE_NAMESPACE,
    userId,
  );
  const [boardStyle, setBoardStyle] = useState<MiniMockExamBoardStyle>(() =>
    initialSaved?.boardStyle === "MULTIPLE_CHOICE" ? "MULTIPLE_CHOICE" : "CEBRASPE",
  );
  const [questionCount, setQuestionCount] = useState<number>(() =>
    typeof initialSaved?.questionCount === "number" &&
    initialSaved.questionCount >= 3 &&
    initialSaved.questionCount <= 5
      ? initialSaved.questionCount
      : 4,
  );
  const [selectedSubjectId, setSelectedSubjectId] = useState<string>(() =>
    typeof initialSaved?.selectedSubjectId === "string" ? initialSaved.selectedSubjectId : "",
  );
  const [generating, setGenerating] = useState(false);
  const [questions, setQuestions] = useState<MiniMockExamQuestion[]>(() =>
    Array.isArray(initialSaved?.questions) ? initialSaved.questions : [],
  );
  const [selectedAnswers, setSelectedAnswers] = useState<Record<number, number>>(() =>
    initialSaved?.selectedAnswers && typeof initialSaved.selectedAnswers === "object"
      ? initialSaved.selectedAnswers
      : {},
  );
  const [savedIndices, setSavedIndices] = useState<Record<number, boolean>>(() =>
    initialSaved?.savedIndices && typeof initialSaved.savedIndices === "object"
      ? initialSaved.savedIndices
      : {},
  );
  const [savingIdx, setSavingIdx] = useState<number | null>(null);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  useEffect(() => {
    if (!userId) {
      return;
    }
    writeUserStorage(MINI_SIMULADO_STORAGE_NAMESPACE, userId, {
      boardStyle,
      questionCount,
      selectedSubjectId,
      questions,
      selectedAnswers,
      savedIndices,
    } satisfies PersistedMiniSimuladoState);
  }, [userId, boardStyle, questionCount, selectedSubjectId, questions, selectedAnswers, savedIndices]);

  useEffect(() => {
    if (!open) {
      setErrorMessage(null);
      return;
    }
    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape") {
        onClose();
      }
    }
    window.addEventListener("keydown", handleKeyDown);
    return () => window.removeEventListener("keydown", handleKeyDown);
  }, [open, onClose]);

  if (!open) {
    return null;
  }

  const blockState = getAiAnalysisBlockState(
    aiQuota,
    isPro
      ? null
      : "O Mini-simulado inédito com IA é exclusivo do plano Pro.",
    aiQuotaLoadFailed,
  );

  const answeredCount = Object.keys(selectedAnswers).length;
  const correctCount = questions.reduce((acc, q, idx) => {
    return selectedAnswers[idx] === q.correctOptionIndex ? acc + 1 : acc;
  }, 0);

  async function handleGenerate() {
    if (!isPro || !blockState.canGenerate || generating) {
      return;
    }
    setGenerating(true);
    setErrorMessage(null);
    try {
      const response = await generateMiniMockExamWithAi({
        subjectId: selectedSubjectId || null,
        boardStyle,
        questionCount,
      });
      setQuestions(response.questions);
      setSelectedAnswers({});
      setSavedIndices({});
      await onQuotaUpdated();
    } catch (err) {
      setErrorMessage(
        extractApiErrorMessage(err, "Não foi possível gerar o mini-simulado inédito com IA."),
      );
    } finally {
      setGenerating(false);
    }
  }

  async function handleSaveQuestionToNotebook(index: number, question: MiniMockExamQuestion) {
    if (savedIndices[index] || savingIdx !== null) {
      return;
    }
    setSavingIdx(index);
    setErrorMessage(null);
    try {
      const correctOption = question.options[question.correctOptionIndex] ?? "";
      const summary =
        question.statement.length > 580
          ? `${question.statement.slice(0, 577)}...`
          : question.statement;
      const detailsParts = [
        question.trapHighlight ? `Pegadinha: ${question.trapHighlight}` : null,
        question.explanation,
      ].filter(Boolean);
      const created = await createTopicErrorNote(question.topicId, {
        summary,
        answer: correctOption || null,
        details: detailsParts.join("\n\n") || null,
        cardType: "BASIC",
      });
      onNoteCreated(created);
      setSavedIndices((prev) => ({ ...prev, [index]: true }));
    } catch (err) {
      setErrorMessage(
        extractApiErrorMessage(err, "Não foi possível salvar a questão no Caderno de Erros."),
      );
    } finally {
      setSavingIdx(null);
    }
  }

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4 backdrop-blur-xs"
      onClick={(event) => {
        if (event.target === event.currentTarget) {
          onClose();
        }
      }}
    >
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby="mini-simulado-ai-title"
        className="max-h-[90vh] w-full max-w-2xl space-y-4 overflow-y-auto rounded-2xl border border-border bg-card p-6 text-card-foreground shadow-xl"
      >
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div className="space-y-1">
            <div className="flex items-center gap-2">
              <Sparkles className="size-5 text-primary" aria-hidden="true" />
              <h2 id="mini-simulado-ai-title" className="text-lg font-semibold tracking-tight">
                Mini-simulado Inédito IA
              </h2>
              <span className="inline-flex items-center gap-1 rounded-full bg-amber-500/15 px-2 py-0.5 text-[11px] font-semibold text-amber-800 dark:text-amber-300">
                <Crown className="size-3" aria-hidden="true" />
                Pro
              </span>
            </div>
            <p className="text-xs text-muted-foreground">
              Questões inéditas estilo banca geradas a partir do seu Caderno de Erros e tópicos frágeis.
            </p>
          </div>
          <Button
            type="button"
            variant="ghost"
            size="sm"
            aria-label="Fechar mini-simulado"
            onClick={onClose}
          >
            <X className="size-4" aria-hidden="true" />
          </Button>
        </div>

        {!isPro ? (
          <div className="space-y-3 rounded-xl border border-amber-500/40 bg-amber-500/10 p-4 text-xs text-amber-900 dark:text-amber-200">
            <p className="font-semibold">
              Recurso exclusivo do plano Pro
            </p>
            <p>
              Transforme os pontos que você mais erra em mini-baterias inéditas de 3 a 5 questões no estilo Cebraspe ou múltipla escolha, com gabarito comentado imediato.
            </p>
            <Button
              type="button"
              size="sm"
              disabled={startingCheckout}
              onClick={onUpgradeToPro}
            >
              {startingCheckout ? "Abrindo checkout..." : "Fazer upgrade para o Pro"}
            </Button>
          </div>
        ) : (
          <AiAnalysisQuotaBar
            quota={aiQuota}
            blockState={blockState}
            startingCheckout={startingCheckout}
            onUpgradeToPro={onUpgradeToPro}
          />
        )}

        <div className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-border bg-muted/20 p-3">
          <div className="flex flex-wrap items-center gap-2">
            <div
              role="group"
              aria-label="Estilo da banca"
              className="inline-flex rounded-md border border-border bg-background p-0.5"
            >
              <button
                type="button"
                aria-pressed={boardStyle === "CEBRASPE"}
                onClick={() => setBoardStyle("CEBRASPE")}
                className={cn(
                  "rounded px-2.5 py-1 text-xs font-medium transition-colors",
                  boardStyle === "CEBRASPE"
                    ? "bg-primary text-primary-foreground shadow-xs"
                    : "text-muted-foreground hover:text-foreground",
                )}
              >
                Cebraspe (Certo/Errado)
              </button>
              <button
                type="button"
                aria-pressed={boardStyle === "MULTIPLE_CHOICE"}
                onClick={() => setBoardStyle("MULTIPLE_CHOICE")}
                className={cn(
                  "rounded px-2.5 py-1 text-xs font-medium transition-colors",
                  boardStyle === "MULTIPLE_CHOICE"
                    ? "bg-primary text-primary-foreground shadow-xs"
                    : "text-muted-foreground hover:text-foreground",
                )}
              >
                Múltipla Escolha
              </button>
            </div>

            <select
              aria-label="Quantidade de questões"
              value={String(questionCount)}
              onChange={(event) => setQuestionCount(Number(event.target.value))}
              className="h-8 rounded-md border border-input bg-background px-2 text-xs outline-none"
            >
              <option value="3">3 questões</option>
              <option value="4">4 questões</option>
              <option value="5">5 questões</option>
            </select>

            {subjectOptions.length > 0 && (
              <select
                aria-label="Filtrar matéria do mini-simulado"
                value={selectedSubjectId}
                onChange={(event) => setSelectedSubjectId(event.target.value)}
                className="h-8 max-w-[190px] rounded-md border border-input bg-background px-2 text-xs outline-none"
              >
                <option value="">Todas as matérias</option>
                {subjectOptions.map((option) => (
                  <option key={option.subjectId} value={option.subjectId}>
                    {option.subjectName}
                  </option>
                ))}
              </select>
            )}
          </div>

          <Button
            type="button"
            size="sm"
            disabled={!isPro || !blockState.canGenerate || generating}
            onClick={() => void handleGenerate()}
          >
            <Sparkles className="size-3.5" aria-hidden="true" />
            {generating
              ? "Elaborando questões..."
              : questions.length > 0
                ? "Gerar novo mini-simulado"
                : "Gerar mini-simulado"}
          </Button>
        </div>

        {errorMessage && (
          <div
            role="alert"
            className="flex items-center gap-2 rounded-lg border border-destructive/40 bg-destructive/10 px-3 py-2 text-xs text-destructive"
          >
            <AlertCircle className="size-4 shrink-0" aria-hidden="true" />
            <span>{errorMessage}</span>
          </div>
        )}

        {questions.length > 0 && (
          <div className="space-y-3">
            <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
              <span className="font-semibold text-foreground">
                {questions.length} {questions.length === 1 ? "questão inédita" : "questões inéditas"}
              </span>
              <div className="flex flex-wrap items-center gap-2">
                {answeredCount > 0 && (
                  <span className="rounded-full bg-muted px-2.5 py-0.5 font-medium text-foreground">
                    Acertos: {correctCount}/{answeredCount} respondidas
                  </span>
                )}
                <button
                  type="button"
                  onClick={() => {
                    setQuestions([]);
                    setSelectedAnswers({});
                    setSavedIndices({});
                    removeUserStorage(MINI_SIMULADO_STORAGE_NAMESPACE, userId);
                  }}
                  className="text-[11px] font-medium text-muted-foreground hover:text-foreground hover:underline"
                >
                  Limpar
                </button>
              </div>
            </div>

            {questions.map((question, idx) => {
              const chosen = selectedAnswers[idx];
              const isAnswered = chosen !== undefined;
              const isCorrect = chosen === question.correctOptionIndex;
              const isSaved = Boolean(savedIndices[idx]);

              return (
                <article
                  key={`${question.topicId}-${idx}`}
                  className="space-y-3 rounded-xl border border-border bg-background p-4 text-sm"
                >
                  <div className="flex flex-wrap items-center justify-between gap-2 text-xs text-muted-foreground">
                    <span className="font-semibold text-foreground">
                      Questão {idx + 1} · {question.subjectName} — {question.topicName}
                    </span>
                  </div>

                  <p className="leading-relaxed text-foreground">{question.statement}</p>

                  <div className="flex flex-col gap-1.5">
                    {question.options.map((optionText, optIdx) => {
                      const isThisSelected = chosen === optIdx;
                      const isThisCorrect = question.correctOptionIndex === optIdx;
                      return (
                        <button
                          key={`${idx}-${optIdx}`}
                          type="button"
                          disabled={isAnswered}
                          onClick={() =>
                            setSelectedAnswers((prev) => ({ ...prev, [idx]: optIdx }))
                          }
                          className={cn(
                            "flex w-full items-center justify-between gap-2 rounded-lg border px-3 py-2 text-left text-xs transition-colors",
                            !isAnswered
                              ? "border-border bg-card hover:border-primary/50 hover:bg-accent"
                              : isThisCorrect
                                ? "border-emerald-500/60 bg-emerald-500/10 text-emerald-900 dark:text-emerald-200"
                                : isThisSelected
                                  ? "border-rose-500/60 bg-rose-500/10 text-rose-900 dark:text-rose-200"
                                  : "border-border/60 bg-muted/20 text-muted-foreground",
                          )}
                        >
                          <span>{optionText}</span>
                          {isAnswered && isThisCorrect && (
                            <CheckCircle2 className="size-4 shrink-0 text-emerald-600" aria-hidden="true" />
                          )}
                        </button>
                      );
                    })}
                  </div>

                  {isAnswered && (
                    <div className="space-y-2 rounded-lg border border-border bg-muted/30 p-3 text-xs">
                      <p
                        className={cn(
                          "font-semibold",
                          isCorrect
                            ? "text-emerald-700 dark:text-emerald-300"
                            : "text-rose-700 dark:text-rose-300",
                        )}
                      >
                        {isCorrect ? "Você acertou!" : "Resposta incorreta."}
                      </p>
                      <p className="text-muted-foreground">{question.explanation}</p>
                      {question.trapHighlight && (
                        <p className="text-[11px] font-medium text-foreground">
                          Pegadinha: {question.trapHighlight}
                        </p>
                      )}
                      <div className="pt-1">
                        {isSaved ? (
                          <span className="inline-flex items-center gap-1 text-[11px] font-medium text-emerald-700 dark:text-emerald-300">
                            <CheckCircle2 className="size-3.5" aria-hidden="true" />
                            Salvo no caderno
                          </span>
                        ) : (
                          <Button
                            type="button"
                            size="sm"
                            variant="outline"
                            disabled={savingIdx === idx}
                            onClick={() => void handleSaveQuestionToNotebook(idx, question)}
                          >
                            <Plus className="size-3.5" aria-hidden="true" />
                            {savingIdx === idx ? "Salvando..." : "Salvar no Caderno de Erros"}
                          </Button>
                        )}
                      </div>
                    </div>
                  )}
                </article>
              );
            })}
          </div>
        )}
      </div>
    </div>
  );
}
