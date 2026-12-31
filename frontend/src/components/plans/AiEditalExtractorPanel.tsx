import { useEffect, useState, type FormEvent, type KeyboardEvent } from "react";
import {
  ArrowDown,
  ArrowUp,
  ChevronDown,
  ChevronUp,
  FileText,
  Loader2,
  Plus,
  Sparkles,
  Trash2,
  Upload,
  X,
} from "lucide-react";
import { Button } from "@/components/ui/button";
import { useOptionalToast } from "@/components/ui/ToastContext";
import { extractApiErrorMessage } from "@/lib/api";
import { readUserStorage, removeUserStorage, writeUserStorage } from "@/lib/persistedState";
import { extractStudyPlanWithAi, importStudyPlanDraft } from "@/plans/studyPlansApi";
import {
  SUBJECT_COLOR_PRESETS,
  type AiQuotaSummary,
  type ExtractedStudyPlanDraft,
  type ImportStudyPlanResponse,
} from "@/plans/types";
import { cn } from "@/lib/utils";

type ExtractInputMode = "pdf" | "text";

interface EditableTopicDraft {
  localId: string;
  name: string;
}

interface EditableSubjectDraft {
  localId: string;
  name: string;
  colorHex: string;
  weight: number;
  topics: EditableTopicDraft[];
  newTopicInput: string;
}

interface AiEditalExtractorPanelProps {
  userId?: string | null;
  quota: AiQuotaSummary | null;
  hasExistingPlans: boolean;
  canStartExtraction: boolean;
  extractionBlockReason: string | null;
  onQuotaChanged: () => Promise<void>;
  onImported: (result: ImportStudyPlanResponse) => Promise<void>;
  onClose: () => void;
  onError: (message: string | null) => void;
}

interface PersistedExtractorDraftState {
  inputMode?: ExtractInputMode;
  rawText?: string;
  extractedDraft?: ExtractedStudyPlanDraft | null;
  planName?: string;
  planDescription?: string;
  planExamDate?: string;
  activatePlan?: boolean;
  editableSubjects?: EditableSubjectDraft[];
}

const EDITAL_EXTRACTOR_NAMESPACE = "edital_extractor";

let nextLocalSeq = 1;

function createLocalId(prefix: string): string {
  nextLocalSeq += 1;
  return `${prefix}-${nextLocalSeq}`;
}

function toEditableSubjects(draft: ExtractedStudyPlanDraft): EditableSubjectDraft[] {
  return draft.subjects.map((subject) => ({
    localId: createLocalId("sub"),
    name: subject.name,
    colorHex: subject.colorHex,
    weight: subject.weight,
    topics: subject.topics.map((topicName) => ({
      localId: createLocalId("top"),
      name: topicName,
    })),
    newTopicInput: "",
  }));
}

export function AiEditalExtractorPanel({
  userId = null,
  quota,
  hasExistingPlans,
  canStartExtraction,
  extractionBlockReason,
  onQuotaChanged,
  onImported,
  onClose,
  onError,
}: AiEditalExtractorPanelProps) {
  const initialDraft = readUserStorage<PersistedExtractorDraftState>(
    EDITAL_EXTRACTOR_NAMESPACE,
    userId,
  );
  const [inputMode, setInputMode] = useState<ExtractInputMode>(() =>
    initialDraft?.inputMode === "text" ? "text" : "pdf",
  );
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [rawText, setRawText] = useState(() =>
    typeof initialDraft?.rawText === "string" ? initialDraft.rawText : "",
  );
  const [extracting, setExtracting] = useState(false);

  const [extractedDraft, setExtractedDraft] = useState<ExtractedStudyPlanDraft | null>(() =>
    initialDraft?.extractedDraft ?? null,
  );
  const [planName, setPlanName] = useState(() =>
    typeof initialDraft?.planName === "string" ? initialDraft.planName : "",
  );
  const [planDescription, setPlanDescription] = useState(() =>
    typeof initialDraft?.planDescription === "string" ? initialDraft.planDescription : "",
  );
  const [planExamDate, setPlanExamDate] = useState(() =>
    typeof initialDraft?.planExamDate === "string" ? initialDraft.planExamDate : "",
  );
  const [activatePlan, setActivatePlan] = useState(() =>
    typeof initialDraft?.activatePlan === "boolean" ? initialDraft.activatePlan : !hasExistingPlans,
  );
  const [editableSubjects, setEditableSubjects] = useState<EditableSubjectDraft[]>(() =>
    Array.isArray(initialDraft?.editableSubjects) ? initialDraft.editableSubjects : [],
  );
  const [collapsedSubjectIds, setCollapsedSubjectIds] = useState<Set<string>>(() => new Set());
  const [importing, setImporting] = useState(false);
  const { showToast } = useOptionalToast();

  useEffect(() => {
    if (!userId) {
      return;
    }
    if (!extractedDraft && !rawText.trim()) {
      removeUserStorage(EDITAL_EXTRACTOR_NAMESPACE, userId);
      return;
    }
    writeUserStorage(EDITAL_EXTRACTOR_NAMESPACE, userId, {
      inputMode,
      rawText,
      extractedDraft,
      planName,
      planDescription,
      planExamDate,
      activatePlan,
      editableSubjects,
    } satisfies PersistedExtractorDraftState);
  }, [
    userId,
    inputMode,
    rawText,
    extractedDraft,
    planName,
    planDescription,
    planExamDate,
    activatePlan,
    editableSubjects,
  ]);

  async function handleExtractSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    onError(null);

    if (inputMode === "pdf" && !selectedFile) {
      onError("Selecione um arquivo PDF (.pdf) antes de gerar o rascunho.");
      return;
    }
    if (inputMode === "text" && rawText.trim().length < 100) {
      onError("Cole ao menos 100 caracteres do conteúdo programático do edital.");
      return;
    }

    setExtracting(true);
    try {
      const draft = await extractStudyPlanWithAi(
        inputMode === "pdf" ? { file: selectedFile } : { rawText: rawText.trim() },
      );
      setExtractedDraft(draft);
      setPlanName(draft.suggestedPlanName ?? "Edital extraído por IA");
      setPlanDescription(draft.suggestedDescription ?? "");
      setPlanExamDate(draft.suggestedExamDate ?? "");
      setActivatePlan(!hasExistingPlans);
      setEditableSubjects(toEditableSubjects(draft));
      setCollapsedSubjectIds(new Set());
      showToast({
        title: "Rascunho extraído com sucesso",
        description: `${draft.subjects.length} matéria(s) pronta(s) para revisão.`,
      });
    } catch (err) {
      onError(
        extractApiErrorMessage(err, "Não foi possível extrair as matérias e tópicos do edital."),
      );
    } finally {
      await onQuotaChanged();
      setExtracting(false);
    }
  }

  function updateSubject(localId: string, updater: (item: EditableSubjectDraft) => EditableSubjectDraft) {
    setEditableSubjects((current) =>
      current.map((item) => (item.localId === localId ? updater(item) : item)),
    );
  }

  function moveSubject(index: number, direction: -1 | 1) {
    const targetIndex = index + direction;
    if (targetIndex < 0 || targetIndex >= editableSubjects.length) {
      return;
    }
    setEditableSubjects((current) => {
      const next = [...current];
      const [moved] = next.splice(index, 1);
      next.splice(targetIndex, 0, moved);
      return next;
    });
  }

  function removeSubject(localId: string) {
    setEditableSubjects((current) => current.filter((item) => item.localId !== localId));
  }

  function addEmptySubject() {
    setEditableSubjects((current) => [
      ...current,
      {
        localId: createLocalId("sub"),
        name: "",
        colorHex: SUBJECT_COLOR_PRESETS[current.length % SUBJECT_COLOR_PRESETS.length],
        weight: 2,
        topics: [],
        newTopicInput: "",
      },
    ]);
  }

  function addTopicToSubject(localId: string) {
    updateSubject(localId, (subject) => {
      const candidate = subject.newTopicInput.trim();
      if (!candidate) {
        return subject;
      }
      return {
        ...subject,
        topics: [...subject.topics, { localId: createLocalId("top"), name: candidate }],
        newTopicInput: "",
      };
    });
  }

  function handleTopicInputKeyDown(
    event: KeyboardEvent<HTMLInputElement>,
    subjectLocalId: string,
  ) {
    if (event.key === "Enter") {
      event.preventDefault();
      addTopicToSubject(subjectLocalId);
    }
  }

  function updateTopicAt(subjectLocalId: string, topicLocalId: string, value: string) {
    updateSubject(subjectLocalId, (subject) => ({
      ...subject,
      topics: subject.topics.map((topic) =>
        topic.localId === topicLocalId ? { ...topic, name: value } : topic,
      ),
    }));
  }

  function removeTopicAt(subjectLocalId: string, topicLocalId: string) {
    updateSubject(subjectLocalId, (subject) => ({
      ...subject,
      topics: subject.topics.filter((topic) => topic.localId !== topicLocalId),
    }));
  }

  function toggleSubjectCollapsed(localId: string) {
    setCollapsedSubjectIds((prev) => {
      const next = new Set(prev);
      if (next.has(localId)) {
        next.delete(localId);
      } else {
        next.add(localId);
      }
      return next;
    });
  }

  function collapseAllSubjects() {
    setCollapsedSubjectIds(new Set(editableSubjects.map((s) => s.localId)));
  }

  function expandAllSubjects() {
    setCollapsedSubjectIds(new Set());
  }

  const totalDraftTopics = editableSubjects.reduce((sum, s) => sum + s.topics.length, 0);

  async function handleConfirmImport(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    onError(null);

    const normalizedSubjects = editableSubjects
      .map((subject) => ({
        name: subject.name.trim(),
        colorHex: subject.colorHex,
        weight: Math.max(1, Math.min(3, subject.weight)),
        topics: subject.topics
          .map((topic) => topic.name.trim())
          .filter((topicName) => topicName.length > 0)
          .map((topicName) => ({ name: topicName, externalQuestionsUrl: null })),
      }))
      .filter((subject) => subject.name.length > 0);

    if (normalizedSubjects.length === 0) {
      onError("Mantenha ao menos uma matéria com nome preenchido antes de salvar o edital.");
      return;
    }

    setImporting(true);
    try {
      const imported = await importStudyPlanDraft({
        name: planName.trim(),
        description: planDescription.trim() || null,
        examDate: planExamDate || null,
        activate: activatePlan,
        subjects: normalizedSubjects,
      });
      removeUserStorage(EDITAL_EXTRACTOR_NAMESPACE, userId);
      await onImported(imported);
    } catch (err) {
      onError(extractApiErrorMessage(err, "Não foi possível salvar o edital revisado."));
    } finally {
      setImporting(false);
    }
  }

  const extractionRemaining = quota?.editalExtraction.remaining ?? null;
  const extractionLimit = quota?.editalExtraction.limit ?? null;

  return (
    <section
      role="region"
      aria-label="Extrator de edital por IA"
      className="space-y-4 rounded-xl border border-primary/30 bg-background p-5 shadow-xs"
    >
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="space-y-1">
          <div className="flex flex-wrap items-center gap-2">
            <Sparkles className="size-4 text-primary" aria-hidden="true" />
            <h2 className="text-base font-semibold">Extrator de Edital por IA</h2>
            {extractionRemaining !== null && extractionLimit !== null && (
              <span className="rounded-full bg-secondary px-2.5 py-0.5 text-xs font-medium text-foreground">
                {extractionRemaining} {extractionRemaining === 1 ? "restante" : "restantes"} este mês ({extractionRemaining}/{extractionLimit})
              </span>
            )}
          </div>
          <p className="text-xs text-muted-foreground">
            Envie o PDF do edital ou cole o conteúdo programático para gerar matérias, tópicos e pesos (1–3) para revisão antes de salvar.
          </p>
        </div>

        <Button
          type="button"
          variant="ghost"
          size="sm"
          onClick={() => {
            removeUserStorage(EDITAL_EXTRACTOR_NAMESPACE, userId);
            onClose();
          }}
          disabled={extracting || importing}
        >
          <X className="size-4" aria-hidden="true" />
          Fechar
        </Button>
      </div>

      {!extractedDraft ? (
        <form onSubmit={(e) => void handleExtractSubmit(e)} className="space-y-4">
          {!canStartExtraction && extractionBlockReason && (
            <div
              role="status"
              className="rounded-lg border border-amber-500/40 bg-amber-500/10 px-3 py-2 text-xs text-foreground"
            >
              {extractionBlockReason}
            </div>
          )}

          <div className="flex flex-wrap gap-2" role="group" aria-label="Formato de entrada do edital">
            <Button
              type="button"
              size="sm"
              variant={inputMode === "pdf" ? "default" : "outline"}
              onClick={() => setInputMode("pdf")}
              disabled={extracting}
            >
              <Upload className="size-3.5" aria-hidden="true" />
              Enviar PDF
            </Button>
            <Button
              type="button"
              size="sm"
              variant={inputMode === "text" ? "default" : "outline"}
              onClick={() => setInputMode("text")}
              disabled={extracting}
            >
              <FileText className="size-3.5" aria-hidden="true" />
              Colar texto
            </Button>
          </div>

          {inputMode === "pdf" ? (
            <div className="space-y-1.5">
              <label htmlFor="ai-extract-pdf-input" className="block text-sm font-medium">
                Arquivo PDF do edital (até 10 MB)
              </label>
              <input
                id="ai-extract-pdf-input"
                type="file"
                accept=".pdf,application/pdf"
                disabled={extracting}
                onChange={(e) => setSelectedFile(e.target.files?.[0] ?? null)}
                className="block w-full cursor-pointer rounded-md border border-input bg-background px-3 py-2 text-sm file:mr-3 file:rounded-sm file:border-0 file:bg-secondary file:px-2.5 file:py-1 file:text-xs file:font-medium"
              />
              {selectedFile && (
                <p className="text-xs text-muted-foreground">
                  Selecionado: {selectedFile.name} ({Math.max(1, Math.round(selectedFile.size / 1024))} KB)
                </p>
              )}
            </div>
          ) : (
            <div className="space-y-1.5">
              <label htmlFor="ai-extract-text-input" className="block text-sm font-medium">
                Conteúdo do edital
              </label>
              <textarea
                id="ai-extract-text-input"
                rows={6}
                value={rawText}
                disabled={extracting}
                onChange={(e) => setRawText(e.target.value)}
                placeholder="Cole aqui o conteúdo programático (matérias e tópicos) do edital..."
                className="w-full rounded-md border border-input bg-background px-3 py-2 text-sm shadow-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              />
              <p className="text-xs text-muted-foreground">
                Mínimo de 100 caracteres e máximo de 120.000 caracteres.
              </p>
            </div>
          )}

          <div className="flex flex-wrap items-center gap-2">
            <Button
              type="submit"
              disabled={extracting || !canStartExtraction}
            >
              {extracting ? (
                <Loader2 className="size-4 animate-spin" aria-hidden="true" />
              ) : (
                <Sparkles className="size-4" aria-hidden="true" />
              )}
              {extracting ? "Analisando edital com IA..." : "Gerar rascunho com IA"}
            </Button>
          </div>

          {extracting && (
            <div className="flex items-center gap-2 rounded-lg border border-primary/30 bg-primary/5 px-3 py-2 text-xs text-muted-foreground">
              <Loader2 className="size-3.5 animate-spin text-primary" aria-hidden="true" />
              <span>Lendo conteúdo e estruturando matérias, pesos e tópicos com IA...</span>
            </div>
          )}
        </form>
      ) : (
        <form
          aria-label="Revisar rascunho extraído por IA"
          onSubmit={(e) => void handleConfirmImport(e)}
          className="space-y-5"
        >
          <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-border bg-secondary/30 px-3 py-2 text-xs text-muted-foreground">
            <span>
              Rascunho gerado via {extractedDraft.sourceType === "PDF" ? "PDF" : "Texto"} ({extractedDraft.modelName}). Nada foi salvo ainda — revise abaixo antes de confirmar.
            </span>
            <Button
              type="button"
              size="sm"
              variant="ghost"
              disabled={importing}
              onClick={() => {
                setExtractedDraft(null);
                removeUserStorage(EDITAL_EXTRACTOR_NAMESPACE, userId);
              }}
            >
              Nova extração
            </Button>
          </div>

          <div className="grid gap-4 sm:grid-cols-3">
            <div className="space-y-1.5 sm:col-span-2">
              <label htmlFor="ai-draft-plan-name" className="block text-sm font-medium">
                Nome do edital extraído
              </label>
              <input
                id="ai-draft-plan-name"
                type="text"
                required
                maxLength={150}
                value={planName}
                onChange={(e) => setPlanName(e.target.value)}
                className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm shadow-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              />
            </div>

            <div className="space-y-1.5">
              <label htmlFor="ai-draft-plan-exam-date" className="block text-sm font-medium">
                Data da prova (opcional)
              </label>
              <input
                id="ai-draft-plan-exam-date"
                type="date"
                value={planExamDate}
                onChange={(e) => setPlanExamDate(e.target.value)}
                className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm shadow-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              />
            </div>
          </div>

          <div className="space-y-1.5">
            <label htmlFor="ai-draft-plan-description" className="block text-sm font-medium">
              Descrição do edital (opcional)
            </label>
            <input
              id="ai-draft-plan-description"
              type="text"
              maxLength={500}
              value={planDescription}
              onChange={(e) => setPlanDescription(e.target.value)}
              className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm shadow-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
            />
          </div>

          <label className="inline-flex cursor-pointer items-center gap-2 text-sm font-medium">
            <input
              type="checkbox"
              checked={activatePlan}
              onChange={(e) => setActivatePlan(e.target.checked)}
              className="size-4 rounded border-input accent-primary"
            />
            Ativar novo edital imediatamente
          </label>

          <div className="space-y-3">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <h3 className="text-sm font-semibold">
                Matérias sugeridas ({editableSubjects.length}) · {totalDraftTopics} tópicos
              </h3>
              <div className="flex flex-wrap items-center gap-1.5">
                <Button
                  type="button"
                  size="sm"
                  variant="ghost"
                  disabled={importing}
                  onClick={
                    collapsedSubjectIds.size >= editableSubjects.length
                      ? expandAllSubjects
                      : collapseAllSubjects
                  }
                >
                  {collapsedSubjectIds.size >= editableSubjects.length
                    ? "Expandir todas"
                    : "Recolher todas"}
                </Button>
                <Button type="button" size="sm" variant="outline" onClick={addEmptySubject} disabled={importing}>
                  <Plus className="size-3.5" aria-hidden="true" />
                  Adicionar matéria
                </Button>
                <Button type="submit" size="sm" disabled={importing} aria-label="Salvar edital pelo topo">
                  Salvar agora
                </Button>
              </div>
            </div>

            <div className="space-y-3">
              {editableSubjects.map((subject, idx) => {
                const isCollapsed = collapsedSubjectIds.has(subject.localId);
                return (
                <div key={subject.localId} className="space-y-3 rounded-lg border border-border p-3.5">
                  <div className="flex flex-wrap items-end gap-3">
                    <div className="min-w-48 flex-1 space-y-1">
                      <label
                        htmlFor={`draft-subject-name-${subject.localId}`}
                        className="block text-xs font-medium text-muted-foreground"
                      >
                        Matéria {idx + 1}
                      </label>
                      <input
                        id={`draft-subject-name-${subject.localId}`}
                        aria-label={`Nome da matéria ${idx + 1}`}
                        type="text"
                        required
                        maxLength={150}
                        value={subject.name}
                        onChange={(e) =>
                          updateSubject(subject.localId, (item) => ({
                            ...item,
                            name: e.target.value,
                          }))
                        }
                        className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm"
                      />
                    </div>

                    <div className="w-28 space-y-1">
                      <label
                        htmlFor={`draft-subject-weight-${subject.localId}`}
                        className="block text-xs font-medium text-muted-foreground"
                      >
                        Peso (1–3)
                      </label>
                      <select
                        id={`draft-subject-weight-${subject.localId}`}
                        aria-label={`Peso da matéria ${idx + 1}`}
                        value={String(subject.weight)}
                        onChange={(e) =>
                          updateSubject(subject.localId, (item) => ({
                            ...item,
                            weight: Number(e.target.value),
                          }))
                        }
                        className="flex h-9 w-full rounded-md border border-input bg-background px-2 py-1 text-sm"
                      >
                        <option value="1">Peso 1</option>
                        <option value="2">Peso 2</option>
                        <option value="3">Peso 3</option>
                      </select>
                    </div>

                    <div className="flex flex-wrap items-center gap-1" role="group" aria-label={`Cor da matéria ${idx + 1}`}>
                      {SUBJECT_COLOR_PRESETS.map((preset) => (
                        <button
                          key={preset}
                          type="button"
                          aria-label={`Selecionar cor ${preset} para matéria ${idx + 1}`}
                          onClick={() =>
                            updateSubject(subject.localId, (item) => ({
                              ...item,
                              colorHex: preset,
                            }))
                          }
                          className={cn(
                            "size-6 rounded-full border-2 transition-transform",
                            subject.colorHex === preset ? "scale-110 border-foreground" : "border-transparent",
                          )}
                          style={{ backgroundColor: preset }}
                        />
                      ))}
                    </div>

                    <div className="flex items-center gap-1">
                      <Button
                        type="button"
                        size="sm"
                        variant="ghost"
                        aria-label={
                          isCollapsed
                            ? `Expandir tópicos da matéria ${idx + 1}`
                            : `Recolher tópicos da matéria ${idx + 1}`
                        }
                        aria-expanded={!isCollapsed}
                        onClick={() => toggleSubjectCollapsed(subject.localId)}
                      >
                        {isCollapsed ? (
                          <ChevronDown className="size-3.5" aria-hidden="true" />
                        ) : (
                          <ChevronUp className="size-3.5" aria-hidden="true" />
                        )}
                      </Button>
                      <Button
                        type="button"
                        size="sm"
                        variant="ghost"
                        aria-label={`Subir matéria ${idx + 1}`}
                        disabled={idx === 0 || importing}
                        onClick={() => moveSubject(idx, -1)}
                      >
                        <ArrowUp className="size-3.5" aria-hidden="true" />
                      </Button>
                      <Button
                        type="button"
                        size="sm"
                        variant="ghost"
                        aria-label={`Descer matéria ${idx + 1}`}
                        disabled={idx === editableSubjects.length - 1 || importing}
                        onClick={() => moveSubject(idx, 1)}
                      >
                        <ArrowDown className="size-3.5" aria-hidden="true" />
                      </Button>
                      <Button
                        type="button"
                        size="sm"
                        variant="ghost"
                        aria-label={`Remover matéria ${idx + 1}`}
                        disabled={editableSubjects.length <= 1 || importing}
                        onClick={() => removeSubject(subject.localId)}
                      >
                        <Trash2 className="size-3.5" aria-hidden="true" />
                      </Button>
                    </div>
                  </div>

                  {!isCollapsed ? (
                    <div className="space-y-2 border-t border-border/60 pt-2.5">
                      <p className="text-xs font-medium text-muted-foreground">
                        Tópicos ({subject.topics.length})
                      </p>
                      <ul className="space-y-1.5">
                        {subject.topics.map((topic, tIdx) => (
                          <li key={topic.localId} className="flex items-center gap-2">
                            <input
                              aria-label={`Tópico ${tIdx + 1} da matéria ${idx + 1}`}
                              type="text"
                              maxLength={300}
                              value={topic.name}
                              onChange={(e) => updateTopicAt(subject.localId, topic.localId, e.target.value)}
                              className="flex h-8 flex-1 rounded-md border border-input bg-background px-2.5 py-1 text-xs"
                            />
                            <Button
                              type="button"
                              size="sm"
                              variant="ghost"
                              aria-label={`Remover tópico ${tIdx + 1} da matéria ${idx + 1}`}
                              onClick={() => removeTopicAt(subject.localId, topic.localId)}
                            >
                              <X className="size-3.5" aria-hidden="true" />
                            </Button>
                          </li>
                        ))}
                      </ul>

                      <div className="flex items-center gap-2">
                        <input
                          aria-label={`Novo tópico para matéria ${idx + 1}`}
                          type="text"
                          maxLength={300}
                          value={subject.newTopicInput}
                          onKeyDown={(e) => handleTopicInputKeyDown(e, subject.localId)}
                          onChange={(e) =>
                            updateSubject(subject.localId, (item) => ({
                              ...item,
                              newTopicInput: e.target.value,
                            }))
                          }
                          placeholder="Adicionar tópico..."
                          className="flex h-8 flex-1 rounded-md border border-input bg-background px-2.5 py-1 text-xs"
                        />
                        <Button
                          type="button"
                          size="sm"
                          variant="outline"
                          onClick={() => addTopicToSubject(subject.localId)}
                        >
                          Adicionar tópico na matéria {idx + 1}
                        </Button>
                      </div>
                    </div>
                  ) : (
                    <p className="border-t border-border/60 pt-2 text-xs text-muted-foreground">
                      {subject.topics.length} tópicos recolhidos — clique na seta para expandir.
                    </p>
                  )}
                </div>
                );
              })}
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <Button type="submit" disabled={importing}>
              {importing ? "Salvando edital..." : "Confirmar e salvar edital"}
            </Button>
            <Button type="button" variant="ghost" disabled={importing} onClick={onClose}>
              Descartar rascunho
            </Button>
          </div>
        </form>
      )}
    </section>
  );
}
