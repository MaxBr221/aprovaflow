import { CheckCircle2, ExternalLink, ImagePlus, Layers, Plus, RotateCw, Sparkles, Trash2, X } from "lucide-react";
import { useEffect, useMemo, useRef, useState, type ClipboardEvent as ReactClipboardEvent } from "react";
import { generateFlashcardsWithAi } from "@/ai/aiApi";
import { getAiAnalysisBlockState } from "@/ai/aiQuotaHelpers";
import type { AiQuotaSummary, GeneratedFlashcardDraft } from "@/ai/types";
import { AiAnalysisQuotaBar } from "@/components/ai/AiAnalysisQuotaBar";
import { FlashcardFieldsForm, type FlashcardInitialDraft } from "@/components/study/FlashcardFieldsForm";
import { Button } from "@/components/ui/button";
import { extractApiErrorMessage } from "@/lib/api";
import { cn } from "@/lib/utils";
import { isSafeExternalUrl } from "@/plans/types";
import {
  createTopicErrorNote,
  reviewErrorNoteFlashcard,
  type FlashcardRating,
  type FlashcardType,
  type SaveTopicErrorNotePayload,
  type TopicErrorNote,
} from "@/study/errorNotesApi";
import { splitClozeSegments } from "@/study/flashcardSm2";

export interface FlashcardTopicOption {
  topicId: string;
  topicName: string;
  subjectName?: string | null;
  externalQuestionsUrl?: string | null;
}

interface FlashcardQueueItem {
  note: TopicErrorNote;
  requeued: boolean;
}

interface ErrorNotesFlashcardsModalProps {
  open: boolean;
  isPro: boolean;
  notes: TopicErrorNote[];
  topicOptions: FlashcardTopicOption[];
  aiQuota?: AiQuotaSummary | null;
  aiQuotaLoadFailed?: boolean;
  startingCheckout?: boolean;
  initialDraft?: (FlashcardInitialDraft & { sourceLabel?: string | null }) | null;
  onInitialDraftConsumed?: () => void;
  onUpgradeToPro?: () => void;
  onQuotaUpdated?: () => Promise<void>;
  onEnsureTopicsLoaded?: () => Promise<void>;
  onClose: () => void;
  onNoteUpdated: (updatedNote: TopicErrorNote) => void;
  onNoteCreated: (createdNote: TopicErrorNote) => void;
}

const MAX_AI_IMAGE_BYTES = 4 * 1024 * 1024;
type SupportedAiImageMime = "image/png" | "image/jpeg" | "image/webp";

interface AiImageAttachment {
  base64: string;
  mimeType: SupportedAiImageMime;
  previewUrl: string;
  fileName: string;
}

const FLASHCARD_ACTION_BUTTONS: ReadonlyArray<{
  rating: FlashcardRating;
  label: string;
  subtitle: string;
  buttonClass: string;
}> = [
  {
    rating: "AGAIN",
    label: "Errei",
    subtitle: "Rever neste treino",
    buttonClass:
      "border-red-500/40 bg-red-500/10 text-red-700 hover:bg-red-500/20 dark:text-red-300",
  },
  {
    rating: "DONE",
    label: "Acertei",
    subtitle: "Sair da fila",
    buttonClass:
      "border-emerald-500/40 bg-emerald-500/10 text-emerald-700 hover:bg-emerald-500/20 dark:text-emerald-300",
  },
];

export function ErrorNotesFlashcardsModal({
  open,
  isPro,
  notes,
  topicOptions,
  aiQuota = null,
  aiQuotaLoadFailed = false,
  startingCheckout = false,
  initialDraft = null,
  onInitialDraftConsumed,
  onUpgradeToPro,
  onQuotaUpdated,
  onEnsureTopicsLoaded,
  onClose,
  onNoteUpdated,
  onNoteCreated,
}: ErrorNotesFlashcardsModalProps) {
  const [queueMode, setQueueMode] = useState<"due" | "all">("due");
  const [queue, setQueue] = useState<FlashcardQueueItem[]>([]);
  const [currentIndex, setCurrentIndex] = useState(0);
  const [flipped, setFlipped] = useState(false);
  const [reviewedCount, setReviewedCount] = useState(0);
  const [saving, setSaving] = useState(false);
  const [createOpen, setCreateOpen] = useState(false);
  const [createTab, setCreateTab] = useState<"manual" | "ai">("manual");
  const [creating, setCreating] = useState(false);
  const [selectedTopicId, setSelectedTopicId] = useState("");
  const [aiSourceText, setAiSourceText] = useState("");
  const [aiPreferredType, setAiPreferredType] = useState<FlashcardType>("BASIC");
  const [aiImage, setAiImage] = useState<AiImageAttachment | null>(null);
  const [generatingAi, setGeneratingAi] = useState(false);
  const [aiDrafts, setAiDrafts] = useState<GeneratedFlashcardDraft[]>([]);
  const [savingAiDrafts, setSavingAiDrafts] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const wasOpenRef = useRef(false);
  const aiImageInputRef = useRef<HTMLInputElement | null>(null);
  const [prevOpenProp, setPrevOpenProp] = useState(false);
  const [prevDraftProp, setPrevDraftProp] = useState<typeof initialDraft>(null);

  if (open !== prevOpenProp || initialDraft !== prevDraftProp) {
    const opening = open && !prevOpenProp;
    const draftArrived = Boolean(initialDraft && initialDraft !== prevDraftProp);
    if (open && (opening || draftArrived)) {
      if (initialDraft) {
        setCreateOpen(true);
        setCreateTab("manual");
      } else if (opening) {
        setCreateOpen(false);
      }
    }
    setPrevOpenProp(open);
    setPrevDraftProp(initialDraft);
  }

  const pendingNotes = useMemo(
    () => notes.filter((note) => !note.resolved),
    [notes],
  );
  const dueNotes = useMemo(
    () => pendingNotes.filter((note) => note.dueToday !== false),
    [pendingNotes],
  );

  function resetDeckForMode(mode: "due" | "all", sourceNotes: TopicErrorNote[]) {
    const activePending = sourceNotes.filter((n) => !n.resolved);
    const activeDue = activePending.filter((n) => n.dueToday !== false);
    const initialList = mode === "due" ? activeDue : activePending;
    setQueue(initialList.map((note) => ({ note, requeued: false })));
    setCurrentIndex(0);
    setFlipped(false);
    setReviewedCount(0);
    setErrorMessage(null);
  }

  useEffect(() => {
    if (open && !wasOpenRef.current) {
      const initialMode: "due" | "all" =
        dueNotes.length > 0 ? "due" : pendingNotes.length > 0 ? "all" : "due";
      setQueueMode(initialMode);
      resetDeckForMode(initialMode, notes);
      setAiDrafts([]);
      setAiSourceText("");
      setAiImage(null);
      setSaving(false);
    }
    wasOpenRef.current = open;
  }, [open, notes, dueNotes.length, pendingNotes.length]);

  useEffect(() => {
    if (!selectedTopicId && topicOptions.length > 0) {
      setSelectedTopicId(topicOptions[0].topicId);
    }
  }, [selectedTopicId, topicOptions]);

  useEffect(() => {
    if (!open) {
      return;
    }
    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape") {
        onClose();
        return;
      }
      const tag = (event.target as HTMLElement | null)?.tagName;
      if (tag === "INPUT" || tag === "TEXTAREA" || tag === "SELECT") {
        return;
      }
      if (event.code === "Space" && !flipped && queue[currentIndex]) {
        event.preventDefault();
        setFlipped(true);
      }
    }
    window.addEventListener("keydown", handleKeyDown);
    return () => window.removeEventListener("keydown", handleKeyDown);
  }, [open, onClose, flipped, queue, currentIndex]);

  if (!open) {
    return null;
  }

  const isCompleted = queue.length === 0 || currentIndex >= queue.length;
  const currentEntry = isCompleted ? null : queue[currentIndex];
  const currentCard = currentEntry?.note ?? null;
  const trimmedAiSource = aiSourceText.trim();
  const hasValidAiImage = isPro && aiImage !== null;
  const aiPrerequisiteReason =
    topicOptions.length === 0
      ? "Cadastre ao menos um tópico em Meus Editais para salvar flashcards."
      : !hasValidAiImage && trimmedAiSource.length < 15
        ? isPro
          ? "Cole pelo menos 15 caracteres ou anexe um print da questão acima."
          : "Cole pelo menos 15 caracteres de lei, erro ou resumo acima."
        : null;
  const aiBlockState = getAiAnalysisBlockState(
    aiQuota,
    aiPrerequisiteReason,
    aiQuotaLoadFailed,
  );

  function handleOpenCreate() {
    const nextOpen = !createOpen;
    setCreateOpen(nextOpen);
    setErrorMessage(null);
    if (nextOpen && onEnsureTopicsLoaded) {
      void onEnsureTopicsLoaded();
    }
  }

  function handleSwitchMode(nextMode: "due" | "all") {
    setQueueMode(nextMode);
    resetDeckForMode(nextMode, notes);
  }

  async function handleRate(rating: FlashcardRating) {
    if (!currentCard || saving) {
      return;
    }
    setSaving(true);
    setErrorMessage(null);
    try {
      const updated = await reviewErrorNoteFlashcard(currentCard.id, rating);
      onNoteUpdated(updated);
      if (rating === "AGAIN") {
        setQueue((prev) => [...prev, { note: updated, requeued: true }]);
      } else {
        setReviewedCount((prev) => prev + 1);
      }
      setFlipped(false);
      setCurrentIndex((prev) => prev + 1);
    } catch (err) {
      setErrorMessage(
        extractApiErrorMessage(err, "Não foi possível registrar a avaliação do flashcard."),
      );
    } finally {
      setSaving(false);
    }
  }

  function enrichCreatedNote(created: TopicErrorNote, targetTopicId: string): TopicErrorNote {
    const topicMeta = topicOptions.find((item) => item.topicId === targetTopicId);
    return {
      ...created,
      topicName: created.topicName ?? topicMeta?.topicName ?? null,
      subjectName: created.subjectName ?? topicMeta?.subjectName ?? null,
    };
  }

  async function handleCreateFlashcard(payload: SaveTopicErrorNotePayload): Promise<boolean> {
    const targetTopicId = selectedTopicId || topicOptions[0]?.topicId;
    if (!targetTopicId) {
      setErrorMessage("Cadastre um tópico em Editais antes de criar um flashcard.");
      return false;
    }
    setCreating(true);
    setErrorMessage(null);
    try {
      const created = await createTopicErrorNote(targetTopicId, payload);
      const enriched = enrichCreatedNote(created, targetTopicId);
      onNoteCreated(enriched);
      setQueue((prev) => [...prev, { note: enriched, requeued: false }]);
      setCreateOpen(false);
      onInitialDraftConsumed?.();
      return true;
    } catch (err) {
      setErrorMessage(
        extractApiErrorMessage(err, "Não foi possível salvar o novo flashcard."),
      );
      return false;
    } finally {
      setCreating(false);
    }
  }

  function attachImageFile(file: File) {
    if (!isPro) {
      setErrorMessage("Enviar ou colar print de questão é exclusivo do plano Pro.");
      return;
    }
    const rawMime = file.type.toLowerCase();
    const normalizedMime = rawMime === "image/jpg" ? "image/jpeg" : rawMime;
    if (
      normalizedMime !== "image/png" &&
      normalizedMime !== "image/jpeg" &&
      normalizedMime !== "image/webp"
    ) {
      setErrorMessage("Formato inválido. Envie uma imagem PNG, JPEG ou WEBP.");
      return;
    }
    if (file.size > MAX_AI_IMAGE_BYTES) {
      setErrorMessage("A imagem excede o limite de 4 MB.");
      return;
    }
    const reader = new FileReader();
    reader.onload = () => {
      const dataUrl = typeof reader.result === "string" ? reader.result : "";
      const commaIdx = dataUrl.indexOf(",");
      const base64 = commaIdx >= 0 ? dataUrl.slice(commaIdx + 1).trim() : "";
      if (!base64) {
        setErrorMessage("Não foi possível ler a imagem selecionada.");
        return;
      }
      setAiImage({
        base64,
        mimeType: normalizedMime,
        previewUrl: dataUrl,
        fileName: file.name || "print-questao.png",
      });
      setErrorMessage(null);
    };
    reader.onerror = () => {
      setErrorMessage("Não foi possível ler o arquivo de imagem.");
    };
    reader.readAsDataURL(file);
  }

  function handleAiSourcePaste(event: ReactClipboardEvent<HTMLTextAreaElement>) {
    const items = event.clipboardData?.items;
    if (!items) {
      return;
    }
    for (const item of Array.from(items)) {
      if (item.type.startsWith("image/")) {
        const file = item.getAsFile();
        if (file) {
          event.preventDefault();
          attachImageFile(file);
        }
        break;
      }
    }
  }

  async function handleGenerateWithAi() {
    const targetTopicId = selectedTopicId || topicOptions[0]?.topicId || null;
    if (!aiBlockState.canGenerate || generatingAi) {
      return;
    }
    setGeneratingAi(true);
    setErrorMessage(null);
    try {
      const response = await generateFlashcardsWithAi({
        topicId: targetTopicId,
        sourceText: trimmedAiSource,
        preferredType: isPro ? aiPreferredType : "BASIC",
        maxCards: 5,
        ...(isPro && aiImage
          ? { imageBase64: aiImage.base64, imageMimeType: aiImage.mimeType }
          : {}),
      });
      setAiDrafts(response.cards);
      if (onQuotaUpdated) {
        await onQuotaUpdated();
      }
    } catch (err) {
      setErrorMessage(
        extractApiErrorMessage(err, "Não foi possível gerar flashcards com IA."),
      );
    } finally {
      setGeneratingAi(false);
    }
  }

  async function handleSaveAiDrafts() {
    const targetTopicId = selectedTopicId || topicOptions[0]?.topicId;
    if (!targetTopicId || aiDrafts.length === 0 || savingAiDrafts) {
      return;
    }
    setSavingAiDrafts(true);
    setErrorMessage(null);

    const remaining: GeneratedFlashcardDraft[] = [];
    let failedMessage: string | null = null;

    for (let i = 0; i < aiDrafts.length; i++) {
      const draft = aiDrafts[i];
      try {
        const created = await createTopicErrorNote(targetTopicId, {
          summary: draft.summary,
          answer: draft.answer,
          details: draft.details,
          cardType: draft.cardType,
          questionUrl: null,
        });
        const enriched = enrichCreatedNote(created, targetTopicId);
        onNoteCreated(enriched);
        setQueue((prev) => [...prev, { note: enriched, requeued: false }]);
      } catch (err) {
        failedMessage = extractApiErrorMessage(err, "Não foi possível salvar todos os rascunhos.");
        remaining.push(...aiDrafts.slice(i));
        break;
      }
    }

    setAiDrafts(remaining);
    if (failedMessage) {
      setErrorMessage(failedMessage);
    } else {
      setAiSourceText("");
      setAiImage(null);
      setCreateOpen(false);
    }
    setSavingAiDrafts(false);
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
        aria-labelledby="anki-flashcards-title"
        className="max-h-[90vh] w-full max-w-xl space-y-4 overflow-y-auto rounded-2xl border border-border bg-card p-6 text-card-foreground shadow-xl"
      >
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div className="space-y-1">
            <div className="flex items-center gap-2">
              <Layers className="size-5 text-primary" aria-hidden="true" />
              <h2
                id="anki-flashcards-title"
                className="text-lg font-semibold tracking-tight"
              >
                Flashcards Anki
              </h2>
            </div>
            <p className="text-xs text-muted-foreground">
              Marque Acertei para concluir e tirar da fila, ou Errei para rever no final do treino.
            </p>
          </div>

          <div className="flex items-center gap-2">
            <Button
              type="button"
              size="sm"
              variant={createOpen ? "secondary" : "outline"}
              onClick={handleOpenCreate}
            >
              <Plus className="size-3.5" aria-hidden="true" />
              Novo flashcard
            </Button>
            {!isCompleted && (
              <span className="rounded-full border border-border px-2.5 py-0.5 text-xs font-semibold">
                {currentIndex + 1} / {queue.length}
              </span>
            )}
            <Button
              type="button"
              size="sm"
              variant="ghost"
              aria-label="Fechar"
              onClick={onClose}
            >
              <X className="size-4" aria-hidden="true" />
            </Button>
          </div>
        </div>

        {pendingNotes.length > dueNotes.length && (
          <div className="flex items-center justify-between gap-2 text-xs">
            <div
              role="group"
              aria-label="Fila de revisão"
              className="inline-flex rounded-lg border border-border bg-muted/40 p-0.5"
            >
              <button
                type="button"
                aria-pressed={queueMode === "due"}
                onClick={() => handleSwitchMode("due")}
                className={cn(
                  "rounded-md px-2.5 py-1 text-xs font-medium transition-colors",
                  queueMode === "due"
                    ? "bg-background text-foreground shadow-xs"
                    : "text-muted-foreground hover:text-foreground",
                )}
              >
                Para hoje ({dueNotes.length})
              </button>
              <button
                type="button"
                aria-pressed={queueMode === "all"}
                onClick={() => handleSwitchMode("all")}
                className={cn(
                  "rounded-md px-2.5 py-1 text-xs font-medium transition-colors",
                  queueMode === "all"
                    ? "bg-background text-foreground shadow-xs"
                    : "text-muted-foreground hover:text-foreground",
                )}
              >
                Todos pendentes ({pendingNotes.length})
              </button>
            </div>
          </div>
        )}

        {errorMessage && (
          <div
            role="alert"
            className="rounded-lg border border-destructive/40 bg-destructive/10 px-3 py-2 text-xs text-destructive"
          >
            {errorMessage}
          </div>
        )}

        {createOpen && (
          <div className="space-y-3 rounded-xl border border-border bg-muted/20 p-3.5">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div
                role="group"
                aria-label="Modo de criação do flashcard"
                className="inline-flex rounded-md border border-border bg-background/80 p-0.5"
              >
                <button
                  type="button"
                  aria-pressed={createTab === "manual"}
                  onClick={() => {
                    setCreateTab("manual");
                    setErrorMessage(null);
                  }}
                  className={cn(
                    "rounded px-2.5 py-1 text-[11px] font-medium transition-colors",
                    createTab === "manual"
                      ? "bg-primary text-primary-foreground shadow-xs"
                      : "text-muted-foreground hover:text-foreground",
                  )}
                >
                  Manual
                </button>
                <button
                  type="button"
                  aria-pressed={createTab === "ai"}
                  onClick={() => {
                    setCreateTab("ai");
                    setErrorMessage(null);
                  }}
                  className={cn(
                    "inline-flex items-center gap-1 rounded px-2.5 py-1 text-[11px] font-medium transition-colors",
                    createTab === "ai"
                      ? "bg-primary text-primary-foreground shadow-xs"
                      : "text-muted-foreground hover:text-foreground",
                  )}
                >
                  <Sparkles className="size-3" aria-hidden="true" />
                  Gerar com IA
                </button>
              </div>

              {topicOptions.length > 0 && (
                <select
                  id="modal-flashcard-topic"
                  aria-label="Tópico do flashcard"
                  value={selectedTopicId}
                  onChange={(event) => setSelectedTopicId(event.target.value)}
                  className="h-7 max-w-[260px] rounded-md border border-input bg-background px-2 text-xs outline-none"
                >
                  {topicOptions.map((item) => (
                    <option key={item.topicId} value={item.topicId}>
                      {item.subjectName ? `${item.subjectName} — ${item.topicName}` : item.topicName}
                    </option>
                  ))}
                </select>
              )}
            </div>

            {createTab === "manual" ? (
              <div className="space-y-2">
                {initialDraft?.sourceLabel && (
                  <p className="text-[11px] font-medium text-primary">
                    Capturado de {initialDraft.sourceLabel} via extensão Chrome.
                  </p>
                )}
                <FlashcardFieldsForm
                  isPro={isPro}
                  busy={creating}
                  disabled={topicOptions.length === 0}
                  submitLabel="Salvar flashcard"
                  initialDraft={initialDraft}
                  onValidationError={setErrorMessage}
                  onSubmit={handleCreateFlashcard}
                />
              </div>
            ) : (
              <div className="space-y-3">
                <AiAnalysisQuotaBar
                  quota={aiQuota}
                  blockState={aiBlockState}
                  startingCheckout={startingCheckout}
                  onUpgradeToPro={onUpgradeToPro}
                />

                <textarea
                  aria-label="Texto base para gerar flashcards com IA"
                  rows={3}
                  maxLength={6000}
                  value={aiSourceText}
                  onChange={(event) => setAiSourceText(event.target.value)}
                  onPaste={handleAiSourcePaste}
                  placeholder={
                    isPro
                      ? "Cole um trecho de lei seca/questão (mín. 15 caracteres) ou cole um print com Ctrl+V..."
                      : "Cole um trecho de lei seca, resumo de aula ou questão errada (mín. 15 caracteres)..."
                  }
                  className="w-full rounded-md border border-input bg-background px-2.5 py-2 text-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
                />

                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="flex flex-wrap items-center gap-2">
                    <input
                      ref={aiImageInputRef}
                      id="ai-flashcard-image-input"
                      type="file"
                      accept="image/png,image/jpeg,image/webp"
                      aria-label="Anexar print ou foto da questão"
                      disabled={!isPro || generatingAi}
                      className="sr-only"
                      onChange={(event) => {
                        const file = event.target.files?.[0];
                        if (file) {
                          attachImageFile(file);
                        }
                        event.target.value = "";
                      }}
                    />
                    <button
                      type="button"
                      disabled={!isPro || generatingAi}
                      onClick={() => aiImageInputRef.current?.click()}
                      className={cn(
                        "inline-flex items-center gap-1.5 rounded-md border border-border bg-background px-2.5 py-1 text-[11px] font-medium transition-colors",
                        !isPro || generatingAi
                          ? "cursor-not-allowed opacity-60"
                          : "hover:bg-accent hover:text-foreground",
                      )}
                    >
                      <ImagePlus className="size-3.5 text-primary" aria-hidden="true" />
                      <span>Anexar print (Ctrl+V)</span>
                      {!isPro && (
                        <span className="rounded bg-amber-500/15 px-1 text-[9px] font-semibold text-amber-800 dark:text-amber-300">
                          Pro
                        </span>
                      )}
                    </button>
                  </div>
                  <span className="text-[11px] text-muted-foreground">
                    PNG, JPEG ou WEBP até 4 MB
                  </span>
                </div>

                {aiImage && (
                  <div className="flex items-center justify-between gap-2 rounded-lg border border-border bg-background px-2.5 py-2 text-xs">
                    <div className="flex min-w-0 items-center gap-2.5">
                      <img
                        src={aiImage.previewUrl}
                        alt="Prévia do print da questão"
                        className="size-10 shrink-0 rounded border border-border object-cover"
                      />
                      <div className="min-w-0">
                        <p className="truncate font-medium text-foreground">
                          Print anexado: {aiImage.fileName}
                        </p>
                        <p className="text-[11px] text-muted-foreground">
                          Pronto para gerar flashcards direto da imagem.
                        </p>
                      </div>
                    </div>
                    <button
                      type="button"
                      aria-label="Remover print"
                      onClick={() => setAiImage(null)}
                      className="inline-flex items-center gap-1 rounded px-2 py-1 text-[11px] text-muted-foreground hover:bg-destructive/10 hover:text-destructive"
                    >
                      <X className="size-3" aria-hidden="true" />
                      Remover
                    </button>
                  </div>
                )}

                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div
                    role="group"
                    aria-label="Formato desejado para IA"
                    className="inline-flex rounded-md border border-border bg-muted/40 p-0.5"
                  >
                    <button
                      type="button"
                      aria-pressed={aiPreferredType === "BASIC"}
                      onClick={() => setAiPreferredType("BASIC")}
                      className={cn(
                        "rounded px-2 py-0.5 text-[11px] font-medium transition-colors",
                        aiPreferredType === "BASIC"
                          ? "bg-background text-foreground shadow-xs"
                          : "text-muted-foreground hover:text-foreground",
                      )}
                    >
                      Pergunta / Resposta
                    </button>
                    <button
                      type="button"
                      aria-pressed={aiPreferredType === "CLOZE"}
                      disabled={!isPro}
                      onClick={() => setAiPreferredType("CLOZE")}
                      className={cn(
                        "inline-flex items-center gap-1 rounded px-2 py-0.5 text-[11px] font-medium transition-colors disabled:cursor-not-allowed disabled:opacity-60",
                        aiPreferredType === "CLOZE"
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

                  <Button
                    type="button"
                    size="sm"
                    disabled={!aiBlockState.canGenerate || generatingAi}
                    onClick={() => void handleGenerateWithAi()}
                  >
                    <Sparkles className="size-3.5" aria-hidden="true" />
                    {generatingAi ? "Gerando..." : "Gerar rascunhos com IA"}
                  </Button>
                </div>

                {aiDrafts.length > 0 && (
                  <div className="space-y-2 border-t border-border pt-2.5">
                    <div className="flex items-center justify-between gap-2 text-xs">
                      <span className="font-semibold text-foreground">
                        {aiDrafts.length}{" "}
                        {aiDrafts.length === 1 ? "rascunho gerado" : "rascunhos gerados"}
                      </span>
                      <Button
                        type="button"
                        size="sm"
                        disabled={savingAiDrafts}
                        onClick={() => void handleSaveAiDrafts()}
                      >
                        {savingAiDrafts
                          ? "Salvando..."
                          : `Salvar flashcards (${aiDrafts.length})`}
                      </Button>
                    </div>
                    <ul className="space-y-2">
                      {aiDrafts.map((draft, index) => (
                        <li
                          key={`${draft.summary}-${index}`}
                          className="flex items-start justify-between gap-2 rounded-lg border border-border bg-background p-2.5 text-xs"
                        >
                          <div className="min-w-0 flex-1 space-y-1">
                            <div className="flex flex-wrap items-center gap-1.5">
                              <span className="font-semibold text-foreground">
                                {draft.summary}
                              </span>
                              {draft.cardType === "CLOZE" && (
                                <span className="rounded border border-primary/30 bg-primary/10 px-1.5 py-0.5 text-[10px] font-medium text-primary">
                                  Lacuna
                                </span>
                              )}
                            </div>
                            {draft.answer && (
                              <p className="text-[11px] font-medium text-emerald-700 dark:text-emerald-300">
                                Gabarito: {draft.answer}
                              </p>
                            )}
                            {draft.details && (
                              <p className="text-[11px] text-muted-foreground">
                                {draft.details}
                              </p>
                            )}
                          </div>
                          <Button
                            type="button"
                            size="icon"
                            variant="ghost"
                            aria-label="Descartar rascunho"
                            className="size-7 shrink-0"
                            onClick={() =>
                              setAiDrafts((prev) => prev.filter((_, idx) => idx !== index))
                            }
                          >
                            <Trash2 className="size-3.5" aria-hidden="true" />
                          </Button>
                        </li>
                      ))}
                    </ul>
                  </div>
                )}
              </div>
            )}
          </div>
        )}

        {isCompleted || !currentCard ? (
          <div className="space-y-4 rounded-xl border border-emerald-500/30 bg-emerald-500/10 p-6 text-center">
            <CheckCircle2
              className="mx-auto size-8 text-emerald-600 dark:text-emerald-400"
              aria-hidden="true"
            />
            <div className="space-y-1">
              <h3 className="text-base font-semibold">
                {queue.length === 0 ? "Nenhum flashcard vencido hoje" : "Treino concluído"}
              </h3>
              <p className="text-xs text-muted-foreground">
                {queue.length === 0
                  ? "Clique em \"Novo flashcard\" acima ou adicione erros nos seus tópicos para começar."
                  : `${reviewedCount} ${
                      reviewedCount === 1
                        ? "acerto concluído e removido da fila"
                        : "acertos concluídos e removidos da fila"
                    }.`}
              </p>
            </div>
            <Button type="button" onClick={onClose}>
              Fechar flashcards
            </Button>
          </div>
        ) : (
          <div className="space-y-4">
            <div className="space-y-3 rounded-xl border border-border bg-muted/20 p-5">
              <div className="flex flex-wrap items-center justify-between gap-2 text-xs text-muted-foreground">
                <div className="flex flex-wrap items-center gap-2">
                  {currentCard.subjectColorHex && (
                    <span
                      className="size-2.5 rounded-full"
                      style={{ backgroundColor: currentCard.subjectColorHex }}
                      aria-hidden="true"
                    />
                  )}
                  {currentCard.subjectName && (
                    <span className="font-medium text-foreground">
                      {currentCard.subjectName}
                    </span>
                  )}
                  {currentCard.topicName && <span>· {currentCard.topicName}</span>}
                </div>
                <div className="flex items-center gap-1.5">
                  {currentCard.cardType === "CLOZE" && (
                    <span className="rounded border border-primary/30 bg-primary/10 px-1.5 py-0.5 text-[10px] font-medium text-primary">
                      Lacuna
                    </span>
                  )}
                  {currentEntry?.requeued && (
                    <span className="rounded border border-amber-500/40 bg-amber-500/10 px-1.5 py-0.5 text-[10px] font-medium text-amber-800 dark:text-amber-300">
                      Reaprender hoje
                    </span>
                  )}
                </div>
              </div>

              <div className="space-y-2">
                <p className="text-[11px] font-medium tracking-wide text-muted-foreground uppercase">
                  Frente
                </p>
                {currentCard.cardType === "CLOZE" ? (
                  <p className="text-base font-semibold leading-relaxed text-foreground">
                    {splitClozeSegments(currentCard.summary).map((segment, index) =>
                      segment.isBlank ? (
                        flipped ? (
                          <span
                            key={index}
                            className="mx-0.5 inline-block rounded bg-emerald-500/20 px-1.5 py-0.5 text-emerald-700 dark:text-emerald-300"
                          >
                            {segment.text}
                          </span>
                        ) : (
                          <span
                            key={index}
                            className="mx-0.5 inline-block rounded border border-dashed border-primary/50 bg-primary/10 px-2 py-0.5 text-primary"
                          >
                            [ ... ]
                          </span>
                        )
                      ) : (
                        <span key={index}>{segment.text}</span>
                      ),
                    )}
                  </p>
                ) : (
                  <p className="text-base font-semibold leading-snug text-foreground">
                    {currentCard.summary}
                  </p>
                )}
              </div>

              {flipped && (
                <div className="space-y-2.5 border-t border-border pt-3">
                  {currentCard.answer && (
                    <div className="rounded-lg border border-emerald-500/30 bg-emerald-500/10 px-3 py-2 text-xs">
                      <span className="font-semibold text-emerald-800 dark:text-emerald-300">
                        Gabarito / Resposta correta:{" "}
                      </span>
                      <span className="font-medium text-foreground">
                        {currentCard.answer}
                      </span>
                    </div>
                  )}

                  {(currentCard.details || (!currentCard.answer && currentCard.cardType !== "CLOZE")) && (
                    <div className="space-y-1">
                      <p className="text-[11px] font-medium tracking-wide text-primary uppercase">
                        Explicação / Artigo
                      </p>
                      <p className="text-sm text-foreground">
                        {currentCard.details && currentCard.details.trim().length > 0
                          ? currentCard.details
                          : "Nenhum detalhe adicional cadastrado nesta ficha."}
                      </p>
                    </div>
                  )}

                  {isSafeExternalUrl(currentCard.questionUrl) && (
                    <a
                      href={currentCard.questionUrl}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="inline-flex items-center gap-1 text-xs font-medium text-primary hover:underline"
                    >
                      Abrir questão original
                      <ExternalLink className="size-3" aria-hidden="true" />
                    </a>
                  )}
                </div>
              )}
            </div>

            {!flipped ? (
              <Button
                type="button"
                className="w-full"
                onClick={() => setFlipped(true)}
              >
                <RotateCw className="size-4" aria-hidden="true" />
                Virar cartão
              </Button>
            ) : (
              <div className="grid grid-cols-2 gap-3">
                {FLASHCARD_ACTION_BUTTONS.map((btn) => (
                  <button
                    key={btn.rating}
                    type="button"
                    disabled={saving}
                    onClick={() => void handleRate(btn.rating)}
                    className={cn(
                      "flex flex-col items-center justify-center rounded-lg border px-3 py-2.5 text-sm font-semibold transition-colors disabled:opacity-60",
                      btn.buttonClass,
                    )}
                  >
                    <span>{btn.label}</span>
                    <span className="text-[11px] font-normal opacity-80">
                      {btn.subtitle}
                    </span>
                  </button>
                ))}
              </div>
            )}
          </div>
        )}
      </div>
    </div>
  );
}
