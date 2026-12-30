import { useState, type FormEvent } from "react";
import { ArrowDown, ArrowUp, Pencil, Plus, Trash2 } from "lucide-react";
import { Button } from "@/components/ui/button";
import { extractApiErrorMessage } from "@/lib/api";
import { cn } from "@/lib/utils";
import {
  createSubject,
  deleteSubject,
  reorderSubjects,
  updateSubject,
} from "@/plans/studyPlansApi";
import { SUBJECT_COLOR_PRESETS, type Subject } from "@/plans/types";

interface SubjectCyclePanelProps {
  planId: string;
  subjects: Subject[];
  loading: boolean;
  selectedSubjectId: string | null;
  onSelectSubject: (subjectId: string) => void;
  onSubjectsChanged: (preferredSubjectId?: string | null) => Promise<void>;
  onError: (message: string | null) => void;
}

type SubjectFormMode = "closed" | "create" | "edit";

export function SubjectCyclePanel({
  planId,
  subjects,
  loading,
  selectedSubjectId,
  onSelectSubject,
  onSubjectsChanged,
  onError,
}: SubjectCyclePanelProps) {
  const [formMode, setFormMode] = useState<SubjectFormMode>("closed");
  const [editingSubjectId, setEditingSubjectId] = useState<string | null>(null);
  const [nameInput, setNameInput] = useState("");
  const [colorInput, setColorInput] = useState<string>(SUBJECT_COLOR_PRESETS[0]);
  const [weightInput, setWeightInput] = useState("2");
  const [busy, setBusy] = useState(false);
  const [confirmDeleteId, setConfirmDeleteId] = useState<string | null>(null);

  function openCreateForm() {
    onError(null);
    setConfirmDeleteId(null);
    setEditingSubjectId(null);
    setNameInput("");
    setColorInput(SUBJECT_COLOR_PRESETS[subjects.length % SUBJECT_COLOR_PRESETS.length]);
    setWeightInput("2");
    setFormMode("create");
  }

  function openEditForm(subject: Subject) {
    onError(null);
    setConfirmDeleteId(null);
    setEditingSubjectId(subject.id);
    setNameInput(subject.name);
    setColorInput(subject.colorHex);
    setWeightInput(String(subject.weight));
    setFormMode("edit");
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    onError(null);
    setBusy(true);
    const payload = {
      name: nameInput.trim(),
      colorHex: colorInput.trim(),
      weight: Number(weightInput),
    };

    try {
      if (formMode === "create") {
        const created = await createSubject(planId, payload);
        setFormMode("closed");
        await onSubjectsChanged(created.id);
      } else if (formMode === "edit" && editingSubjectId) {
        const updated = await updateSubject(planId, editingSubjectId, payload);
        setFormMode("closed");
        setEditingSubjectId(null);
        await onSubjectsChanged(updated.id);
      }
    } catch (err) {
      onError(extractApiErrorMessage(err, "Não foi possível salvar a matéria."));
    } finally {
      setBusy(false);
    }
  }

  async function handleMove(index: number, delta: -1 | 1) {
    const targetIndex = index + delta;
    if (targetIndex < 0 || targetIndex >= subjects.length) {
      return;
    }
    onError(null);
    setBusy(true);
    const reorderedIds = subjects.map((s) => s.id);
    const [moved] = reorderedIds.splice(index, 1);
    reorderedIds.splice(targetIndex, 0, moved);

    try {
      await reorderSubjects(planId, reorderedIds);
      await onSubjectsChanged(selectedSubjectId);
    } catch (err) {
      onError(extractApiErrorMessage(err, "Não foi possível reordenar o ciclo."));
    } finally {
      setBusy(false);
    }
  }

  async function handleDelete(subjectId: string) {
    onError(null);
    setBusy(true);
    try {
      await deleteSubject(planId, subjectId);
      setConfirmDeleteId(null);
      if (editingSubjectId === subjectId) {
        setFormMode("closed");
        setEditingSubjectId(null);
      }
      await onSubjectsChanged(selectedSubjectId === subjectId ? null : selectedSubjectId);
    } catch (err) {
      onError(extractApiErrorMessage(err, "Não foi possível excluir a matéria."));
    } finally {
      setBusy(false);
    }
  }

  return (
    <section
      aria-label="Ciclo de estudos"
      className="space-y-3 rounded-xl border border-border p-4 md:col-span-5"
    >
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h3 className="text-sm font-semibold">Ciclo de Estudos ({subjects.length})</h3>
        <Button type="button" size="sm" variant="outline" disabled={busy} onClick={openCreateForm}>
          <Plus className="size-3.5" aria-hidden="true" />
          Nova matéria
        </Button>
      </div>

      {formMode !== "closed" && (
        <form
          onSubmit={(e) => void handleSubmit(e)}
          className="space-y-3 rounded-lg border border-border bg-secondary/20 p-3"
        >
          <div className="space-y-1">
            <label htmlFor="subject-name-input" className="block text-xs font-medium">
              Nome da matéria
            </label>
            <input
              id="subject-name-input"
              type="text"
              required
              maxLength={150}
              value={nameInput}
              onChange={(e) => setNameInput(e.target.value)}
              placeholder="Ex.: Direito Penal"
              className="flex h-8 w-full rounded-md border border-input bg-background px-2.5 py-1 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
            />
          </div>

          <div className="grid grid-cols-2 gap-2">
            <div className="space-y-1">
              <label htmlFor="subject-color-input" className="block text-xs font-medium">
                Cor da matéria
              </label>
              <div className="flex items-center gap-1.5">
                <span
                  className="inline-block size-5 shrink-0 rounded-full border border-border"
                  style={{ backgroundColor: colorInput }}
                  aria-hidden="true"
                />
                <input
                  id="subject-color-input"
                  type="text"
                  required
                  pattern="^#[0-9A-Fa-f]{6}$"
                  value={colorInput}
                  onChange={(e) => setColorInput(e.target.value)}
                  className="flex h-8 w-full rounded-md border border-input bg-background px-2 py-1 text-xs uppercase outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
                />
              </div>
              <div className="flex flex-wrap gap-1 pt-1">
                {SUBJECT_COLOR_PRESETS.map((preset) => (
                  <button
                    key={preset}
                    type="button"
                    aria-label={`Selecionar cor ${preset}`}
                    onClick={() => setColorInput(preset)}
                    className={cn(
                      "size-4 rounded-full border",
                      colorInput.toUpperCase() === preset ? "ring-2 ring-ring" : "border-border",
                    )}
                    style={{ backgroundColor: preset }}
                  />
                ))}
              </div>
            </div>

            <div className="space-y-1">
              <label htmlFor="subject-weight-select" className="block text-xs font-medium">
                Peso da matéria
              </label>
              <select
                id="subject-weight-select"
                value={weightInput}
                onChange={(e) => setWeightInput(e.target.value)}
                className="flex h-8 w-full rounded-md border border-input bg-background px-2 py-1 text-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              >
                <option value="1">1 — Baixo</option>
                <option value="2">2 — Médio</option>
                <option value="3">3 — Alto</option>
              </select>
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <Button type="submit" size="sm" disabled={busy}>
              {formMode === "create" ? "Adicionar matéria" : "Salvar matéria"}
            </Button>
            <Button
              type="button"
              size="sm"
              variant="ghost"
              disabled={busy}
              onClick={() => {
                setFormMode("closed");
                setEditingSubjectId(null);
              }}
            >
              Cancelar
            </Button>
          </div>
        </form>
      )}

      {loading ? (
        <p className="text-xs text-muted-foreground">Carregando matérias...</p>
      ) : subjects.length === 0 ? (
        <p className="text-xs text-muted-foreground">
          Nenhuma matéria adicionada neste edital ainda.
        </p>
      ) : (
        <ul className="space-y-2">
          {subjects.map((subject, index) => {
            const isSelected = subject.id === selectedSubjectId;
            return (
              <li
                key={subject.id}
                className={cn(
                  "rounded-lg border p-2.5 transition-colors",
                  isSelected ? "border-primary bg-primary/5" : "border-border",
                )}
              >
                <div className="flex items-start justify-between gap-2">
                  <button
                    type="button"
                    onClick={() => onSelectSubject(subject.id)}
                    className="flex flex-1 items-center gap-2 text-left text-sm"
                  >
                    <span
                      className="inline-block size-3 shrink-0 rounded-full"
                      style={{ backgroundColor: subject.colorHex }}
                      aria-hidden="true"
                    />
                    <span className="font-medium">{subject.name}</span>
                  </button>
                  <span className="shrink-0 text-xs text-muted-foreground">
                    Peso {subject.weight}
                  </span>
                </div>

                <div className="mt-2 flex flex-wrap items-center justify-end gap-1">
                  <Button
                    type="button"
                    size="icon"
                    variant="ghost"
                    className="size-7"
                    aria-label={`Mover ${subject.name} para cima`}
                    disabled={busy || index === 0}
                    onClick={() => void handleMove(index, -1)}
                  >
                    <ArrowUp className="size-3.5" aria-hidden="true" />
                  </Button>
                  <Button
                    type="button"
                    size="icon"
                    variant="ghost"
                    className="size-7"
                    aria-label={`Mover ${subject.name} para baixo`}
                    disabled={busy || index === subjects.length - 1}
                    onClick={() => void handleMove(index, 1)}
                  >
                    <ArrowDown className="size-3.5" aria-hidden="true" />
                  </Button>
                  <Button
                    type="button"
                    size="icon"
                    variant="ghost"
                    className="size-7"
                    aria-label={`Editar ${subject.name}`}
                    disabled={busy}
                    onClick={() => openEditForm(subject)}
                  >
                    <Pencil className="size-3.5" aria-hidden="true" />
                  </Button>

                  {confirmDeleteId === subject.id ? (
                    <div
                      role="group"
                      aria-label="Confirmar exclusão da matéria"
                      className="flex items-center gap-1"
                    >
                      <Button
                        type="button"
                        size="sm"
                        variant="destructive"
                        className="h-7 px-2 text-xs"
                        disabled={busy}
                        onClick={() => void handleDelete(subject.id)}
                      >
                        Confirmar exclusão
                      </Button>
                      <Button
                        type="button"
                        size="sm"
                        variant="ghost"
                        className="h-7 px-2 text-xs"
                        disabled={busy}
                        onClick={() => setConfirmDeleteId(null)}
                      >
                        Cancelar
                      </Button>
                    </div>
                  ) : (
                    <Button
                      type="button"
                      size="icon"
                      variant="ghost"
                      className="size-7"
                      aria-label={`Excluir ${subject.name}`}
                      disabled={busy}
                      onClick={() => setConfirmDeleteId(subject.id)}
                    >
                      <Trash2 className="size-3.5" aria-hidden="true" />
                    </Button>
                  )}
                </div>
              </li>
            );
          })}
        </ul>
      )}
    </section>
  );
}
