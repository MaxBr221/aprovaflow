import { useState, type FormEvent } from "react";
import { Button } from "@/components/ui/button";
import { extractApiErrorMessage } from "@/lib/api";
import type { StudyPlan } from "@/plans/types";
import { createMockExam, updateMockExam } from "./mockExamsApi";
import {
  computeMockExamPreview,
  formatScoreTwoDecimalsPtBr,
  todayLocalDateInputValue,
} from "./mockExamScoring";
import {
  MAX_MOCK_EXAM_QUESTIONS,
  MOCK_EXAM_SCORING_OPTIONS,
  type MockExam,
  type MockExamScoringMode,
  type SaveMockExamPayload,
} from "./types";

export interface MockExamFormModalProps {
  plans: StudyPlan[];
  defaultPlanId: string;
  editingExam: MockExam | null;
  onClose: () => void;
  onSaved: (saved: MockExam) => void;
}

export function MockExamFormModal({
  plans,
  defaultPlanId,
  editingExam,
  onClose,
  onSaved,
}: MockExamFormModalProps) {
  const isEditing = editingExam !== null;

  const [planId, setPlanId] = useState(
    editingExam?.planId ?? defaultPlanId ?? plans[0]?.id ?? "",
  );
  const [title, setTitle] = useState(editingExam?.title ?? "");
  const [takenOn, setTakenOn] = useState(
    editingExam?.takenOn ?? todayLocalDateInputValue(),
  );
  const [scoringMode, setScoringMode] = useState<MockExamScoringMode>(
    editingExam?.scoringMode ?? "CEBRASPE",
  );
  const [wrongPenaltyInput, setWrongPenaltyInput] = useState(
    editingExam ? String(editingExam.wrongPenalty) : "0.25",
  );
  const [totalInput, setTotalInput] = useState(
    editingExam ? String(editingExam.totalQuestions) : "120",
  );
  const [correctInput, setCorrectInput] = useState(
    editingExam ? String(editingExam.correctAnswers) : "0",
  );
  const [wrongInput, setWrongInput] = useState(
    editingExam ? String(editingExam.wrongAnswers) : "0",
  );
  const [blankInput, setBlankInput] = useState(
    editingExam ? String(editingExam.blankAnswers) : "120",
  );
  const [durationInput, setDurationInput] = useState(
    editingExam?.durationMinutes ? String(editingExam.durationMinutes) : "",
  );
  const [notes, setNotes] = useState(editingExam?.notes ?? "");
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const preview = computeMockExamPreview({
    scoringMode,
    wrongPenaltyRaw: wrongPenaltyInput,
    totalQuestionsRaw: totalInput,
    correctAnswersRaw: correctInput,
    wrongAnswersRaw: wrongInput,
    blankAnswersRaw: blankInput,
  });

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();

    if (!planId) {
      setError("Selecione um edital para vincular o simulado.");
      return;
    }
    if (!title.trim()) {
      setError("Informe o título do simulado.");
      return;
    }
    if (!takenOn) {
      setError("Informe a data de realização do simulado.");
      return;
    }
    if (!preview.ok) {
      setError(preview.error);
      return;
    }

    let resolvedDuration: number | null = null;
    if (durationInput.trim() !== "") {
      const parsedDuration = Number(durationInput.trim());
      if (!Number.isInteger(parsedDuration) || parsedDuration <= 0) {
        setError("A duração em minutos deve ser um número inteiro maior que zero.");
        return;
      }
      resolvedDuration = parsedDuration;
    }

    const payload: SaveMockExamPayload = {
      planId,
      title: title.trim(),
      takenOn,
      scoringMode,
      wrongPenalty: scoringMode === "CUSTOM" ? preview.resolvedPenalty : null,
      totalQuestions: Number(totalInput),
      correctAnswers: Number(correctInput),
      wrongAnswers: Number(wrongInput),
      blankAnswers: Number(blankInput),
      durationMinutes: resolvedDuration,
      notes: notes.trim() ? notes.trim() : null,
    };

    setSaving(true);
    setError(null);
    try {
      const saved = isEditing
        ? await updateMockExam(editingExam.id, payload)
        : await createMockExam(payload);
      onSaved(saved);
    } catch (err) {
      setError(
        extractApiErrorMessage(err, "Não foi possível salvar o simulado."),
      );
    } finally {
      setSaving(false);
    }
  }

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 px-4">
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby="mock-exam-modal-title"
        className="max-h-[90vh] w-full max-w-lg space-y-4 overflow-y-auto rounded-xl border border-border bg-background p-6 shadow-lg"
      >
        <div className="space-y-1">
          <h2 id="mock-exam-modal-title" className="text-lg font-semibold">
            {isEditing ? "Editar simulado" : "Registrar simulado"}
          </h2>
          <p className="text-xs text-muted-foreground">
            As notas bruta, líquida e de aproveitamento são calculadas automaticamente.
          </p>
        </div>

        {error && (
          <div
            role="alert"
            className="rounded-md border border-destructive/40 bg-destructive/10 px-3 py-2 text-sm text-destructive"
          >
            {error}
          </div>
        )}

        <form onSubmit={(e) => void handleSubmit(e)} className="space-y-3.5">
          <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
            <div className="space-y-1">
              <label htmlFor="mock-exam-form-plan" className="block text-xs font-medium">
                Edital
              </label>
              <select
                id="mock-exam-form-plan"
                value={planId}
                onChange={(e) => setPlanId(e.target.value)}
                className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              >
                {plans.map((plan) => (
                  <option key={plan.id} value={plan.id}>
                    {plan.name}
                  </option>
                ))}
              </select>
            </div>

            <div className="space-y-1">
              <label htmlFor="mock-exam-form-date" className="block text-xs font-medium">
                Data de realização
              </label>
              <input
                id="mock-exam-form-date"
                type="date"
                value={takenOn}
                onChange={(e) => setTakenOn(e.target.value)}
                className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              />
            </div>
          </div>

          <div className="space-y-1">
            <label htmlFor="mock-exam-form-title" className="block text-xs font-medium">
              Título do simulado
            </label>
            <input
              id="mock-exam-form-title"
              type="text"
              maxLength={150}
              placeholder="Ex.: Simulado PF #03 - Cebraspe"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
            />
          </div>

          <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
            <div className="space-y-1">
              <label htmlFor="mock-exam-form-mode" className="block text-xs font-medium">
                Critério de pontuação
              </label>
              <select
                id="mock-exam-form-mode"
                value={scoringMode}
                onChange={(e) =>
                  setScoringMode(e.target.value as MockExamScoringMode)
                }
                className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              >
                {MOCK_EXAM_SCORING_OPTIONS.map((option) => (
                  <option key={option.value} value={option.value}>
                    {option.label}
                  </option>
                ))}
              </select>
            </div>

            {scoringMode === "CUSTOM" && (
              <div className="space-y-1">
                <label htmlFor="mock-exam-form-penalty" className="block text-xs font-medium">
                  Penalidade por erro (pontos)
                </label>
                <input
                  id="mock-exam-form-penalty"
                  type="number"
                  min={0}
                  max={2}
                  step="any"
                  value={wrongPenaltyInput}
                  onChange={(e) => setWrongPenaltyInput(e.target.value)}
                  className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
                />
              </div>
            )}
          </div>

          <div className="grid grid-cols-2 gap-3 sm:grid-cols-4">
            <div className="space-y-1">
              <label htmlFor="mock-exam-form-total" className="block text-xs font-medium">
                Total de questões
              </label>
              <input
                id="mock-exam-form-total"
                type="number"
                min={1}
                max={MAX_MOCK_EXAM_QUESTIONS}
                step={1}
                value={totalInput}
                onChange={(e) => setTotalInput(e.target.value)}
                className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              />
            </div>

            <div className="space-y-1">
              <label htmlFor="mock-exam-form-correct" className="block text-xs font-medium">
                Acertos
              </label>
              <input
                id="mock-exam-form-correct"
                type="number"
                min={0}
                step={1}
                value={correctInput}
                onChange={(e) => setCorrectInput(e.target.value)}
                className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              />
            </div>

            <div className="space-y-1">
              <label htmlFor="mock-exam-form-wrong" className="block text-xs font-medium">
                Erros
              </label>
              <input
                id="mock-exam-form-wrong"
                type="number"
                min={0}
                step={1}
                value={wrongInput}
                onChange={(e) => setWrongInput(e.target.value)}
                className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              />
            </div>

            <div className="space-y-1">
              <label htmlFor="mock-exam-form-blank" className="block text-xs font-medium">
                Em branco
              </label>
              <input
                id="mock-exam-form-blank"
                type="number"
                min={0}
                step={1}
                value={blankInput}
                onChange={(e) => setBlankInput(e.target.value)}
                className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              />
            </div>
          </div>

          <div className="rounded-lg border border-border bg-muted/30 px-3 py-2 text-xs">
            {preview.ok ? (
              <div className="flex flex-wrap items-center justify-between gap-2 text-foreground">
                <span className="font-medium">
                  {`Nota bruta prevista: ${formatScoreTwoDecimalsPtBr(preview.rawScore)}`}
                </span>
                <span className="font-semibold">
                  {`Nota líquida prevista: ${formatScoreTwoDecimalsPtBr(preview.netScore)} (${formatScoreTwoDecimalsPtBr(preview.netPercentage)}%)`}
                </span>
              </div>
            ) : (
              <span className="text-muted-foreground">{preview.error}</span>
            )}
          </div>

          <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
            <div className="space-y-1">
              <label htmlFor="mock-exam-form-duration" className="block text-xs font-medium">
                Duração opcional (min)
              </label>
              <input
                id="mock-exam-form-duration"
                type="number"
                min={1}
                step={1}
                placeholder="Ex.: 240"
                value={durationInput}
                onChange={(e) => setDurationInput(e.target.value)}
                className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              />
            </div>

            <div className="space-y-1">
              <label htmlFor="mock-exam-form-notes" className="block text-xs font-medium">
                Observações (opcional)
              </label>
              <input
                id="mock-exam-form-notes"
                type="text"
                maxLength={500}
                placeholder="Ex.: Boa gestão em Discursiva"
                value={notes}
                onChange={(e) => setNotes(e.target.value)}
                className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              />
            </div>
          </div>

          <div className="flex flex-wrap items-center justify-end gap-2 pt-2">
            <Button
              type="button"
              variant="ghost"
              disabled={saving}
              onClick={onClose}
            >
              Cancelar
            </Button>
            <Button type="submit" disabled={saving}>
              {saving
                ? "Salvando..."
                : isEditing
                  ? "Salvar alterações"
                  : "Salvar simulado"}
            </Button>
          </div>
        </form>
      </div>
    </div>
  );
}
