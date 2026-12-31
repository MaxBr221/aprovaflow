import { useState, type FormEvent } from "react";
import { BookMarked, ExternalLink, ListPlus, Pencil, Play, Plus, Trash2 } from "lucide-react";
import { Link } from "react-router-dom";
import { TopicErrorNotesPanel } from "@/components/study/TopicErrorNotesPanel";
import { Button } from "@/components/ui/button";
import { useOptionalToast } from "@/components/ui/ToastContext";
import { extractApiErrorMessage } from "@/lib/api";
import { cn } from "@/lib/utils";
import {
  bulkCreateTopics,
  createTopic,
  deleteTopic,
  toggleTopicComplete,
  updateTopic,
} from "@/plans/studyPlansApi";
import { isSafeExternalUrl, type Subject, type Topic } from "@/plans/types";

interface TopicsPanelProps {
  subject: Subject | null;
  topics: Topic[];
  loading: boolean;
  onTopicsChanged: () => Promise<void>;
  onError: (message: string | null) => void;
}

type TopicPanelMode = "closed" | "create" | "edit" | "bulk";

export function TopicsPanel({
  subject,
  topics,
  loading,
  onTopicsChanged,
  onError,
}: TopicsPanelProps) {
  const [mode, setMode] = useState<TopicPanelMode>("closed");
  const [editingTopicId, setEditingTopicId] = useState<string | null>(null);
  const [nameInput, setNameInput] = useState("");
  const [urlInput, setUrlInput] = useState("");
  const [bulkText, setBulkText] = useState("");
  const [busy, setBusy] = useState(false);
  const [confirmDeleteId, setConfirmDeleteId] = useState<string | null>(null);
  const [expandedErrorTopicId, setExpandedErrorTopicId] = useState<string | null>(null);
  const { showToast } = useOptionalToast();

  const completedCount = topics.filter((topic) => topic.completed).length;
  const progressPct =
    topics.length > 0 ? Math.round((completedCount / topics.length) * 100) : 0;

  function openCreateForm() {
    onError(null);
    setConfirmDeleteId(null);
    setEditingTopicId(null);
    setNameInput("");
    setUrlInput("");
    setMode("create");
  }

  function openEditForm(topic: Topic) {
    onError(null);
    setConfirmDeleteId(null);
    setEditingTopicId(topic.id);
    setNameInput(topic.name);
    setUrlInput(topic.externalQuestionsUrl ?? "");
    setMode("edit");
  }

  function openBulkForm() {
    onError(null);
    setConfirmDeleteId(null);
    setEditingTopicId(null);
    setBulkText("");
    setMode("bulk");
  }

  async function handleSaveTopic(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!subject) {
      return;
    }
    onError(null);
    setBusy(true);
    const payload = {
      name: nameInput.trim(),
      externalQuestionsUrl: urlInput.trim() || null,
    };

    try {
      if (mode === "create") {
        await createTopic(subject.id, payload);
      } else if (mode === "edit" && editingTopicId) {
        await updateTopic(subject.id, editingTopicId, payload);
      }
      setMode("closed");
      setEditingTopicId(null);
      await onTopicsChanged();
      showToast({
        title: mode === "create" ? "Tópico adicionado" : "Tópico atualizado",
      });
    } catch (err) {
      onError(extractApiErrorMessage(err, "Não foi possível salvar o tópico."));
    } finally {
      setBusy(false);
    }
  }

  async function handleBulkSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!subject) {
      return;
    }
    onError(null);
    setBusy(true);
    try {
      await bulkCreateTopics(subject.id, bulkText);
      setMode("closed");
      setBulkText("");
      await onTopicsChanged();
      showToast({ title: "Tópicos importados em lote" });
    } catch (err) {
      onError(extractApiErrorMessage(err, "Não foi possível importar os tópicos."));
    } finally {
      setBusy(false);
    }
  }

  async function handleToggle(topicId: string) {
    if (!subject) {
      return;
    }
    onError(null);
    setBusy(true);
    try {
      await toggleTopicComplete(subject.id, topicId);
      await onTopicsChanged();
    } catch (err) {
      onError(extractApiErrorMessage(err, "Não foi possível atualizar a conclusão do tópico."));
    } finally {
      setBusy(false);
    }
  }

  async function handleDelete(topicId: string) {
    if (!subject) {
      return;
    }
    onError(null);
    setBusy(true);
    try {
      await deleteTopic(subject.id, topicId);
      setConfirmDeleteId(null);
      if (editingTopicId === topicId) {
        setMode("closed");
        setEditingTopicId(null);
      }
      await onTopicsChanged();
    } catch (err) {
      onError(extractApiErrorMessage(err, "Não foi possível excluir o tópico."));
    } finally {
      setBusy(false);
    }
  }

  return (
    <section
      aria-label="Tópicos da matéria"
      className="space-y-3 rounded-xl border border-border p-4 md:col-span-7"
    >
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h3 className="text-sm font-semibold">
          {subject
            ? `Tópicos — ${subject.name} (${topics.length})`
            : "Tópicos da Matéria"}
        </h3>

        {subject && (
          <div className="flex flex-wrap items-center gap-1.5">
            <Button type="button" size="sm" variant="outline" disabled={busy} onClick={openCreateForm}>
              <Plus className="size-3.5" aria-hidden="true" />
              Novo tópico
            </Button>
            <Button type="button" size="sm" variant="secondary" disabled={busy} onClick={openBulkForm}>
              <ListPlus className="size-3.5" aria-hidden="true" />
              Adicionar em lote
            </Button>
          </div>
        )}
      </div>

      {subject && topics.length > 0 && (
        <div className="space-y-1.5">
          <div className="flex items-center justify-between text-xs text-muted-foreground">
            <span>Progresso na matéria</span>
            <span className="font-medium text-foreground">
              {completedCount} de {topics.length} concluídos ({progressPct}%)
            </span>
          </div>
          <div className="h-2 w-full overflow-hidden rounded-full bg-secondary">
            <div
              className="h-full rounded-full bg-emerald-500 transition-all"
              style={{ width: `${progressPct}%` }}
            />
          </div>
        </div>
      )}

      {subject && (mode === "create" || mode === "edit") && (
        <form
          onSubmit={(e) => void handleSaveTopic(e)}
          className="space-y-3 rounded-lg border border-border bg-secondary/20 p-3"
        >
          <div className="space-y-1">
            <label htmlFor="topic-name-input" className="block text-xs font-medium">
              Nome do tópico
            </label>
            <input
              id="topic-name-input"
              type="text"
              required
              maxLength={300}
              value={nameInput}
              onChange={(e) => setNameInput(e.target.value)}
              placeholder="Ex.: Atos Administrativos"
              className="flex h-8 w-full rounded-md border border-input bg-background px-2.5 py-1 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
            />
          </div>

          <div className="space-y-1">
            <label htmlFor="topic-url-input" className="block text-xs font-medium">
              Link do caderno de questões (Tec / Qconcursos)
            </label>
            <input
              id="topic-url-input"
              type="url"
              maxLength={1000}
              value={urlInput}
              onChange={(e) => setUrlInput(e.target.value)}
              placeholder="https://www.tecconcursos.com.br/..."
              className="flex h-8 w-full rounded-md border border-input bg-background px-2.5 py-1 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
            />
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <Button type="submit" size="sm" disabled={busy}>
              {mode === "create" ? "Adicionar tópico" : "Salvar tópico"}
            </Button>
            <Button
              type="button"
              size="sm"
              variant="ghost"
              disabled={busy}
              onClick={() => {
                setMode("closed");
                setEditingTopicId(null);
              }}
            >
              Cancelar
            </Button>
          </div>
        </form>
      )}

      {subject && mode === "bulk" && (
        <form
          onSubmit={(e) => void handleBulkSubmit(e)}
          className="space-y-3 rounded-lg border border-border bg-secondary/20 p-3"
        >
          <div className="space-y-1">
            <label htmlFor="topics-bulk-textarea" className="block text-xs font-medium">
              Lista de tópicos (um por linha)
            </label>
            <textarea
              id="topics-bulk-textarea"
              required
              rows={5}
              value={bulkText}
              onChange={(e) => setBulkText(e.target.value)}
              placeholder={"Cole aqui os tópicos do edital (um por linha)\nEx.: Inquérito Policial\nAção Penal"}
              className="w-full rounded-md border border-input bg-background px-2.5 py-2 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
            />
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <Button type="submit" size="sm" disabled={busy}>
              Importar tópicos
            </Button>
            <Button
              type="button"
              size="sm"
              variant="ghost"
              disabled={busy}
              onClick={() => setMode("closed")}
            >
              Cancelar
            </Button>
          </div>
        </form>
      )}

      {!subject ? (
        <p className="text-xs text-muted-foreground">
          Selecione ou crie uma matéria no ciclo para gerenciar seus tópicos.
        </p>
      ) : loading ? (
        <p className="text-xs text-muted-foreground">Carregando tópicos...</p>
      ) : topics.length === 0 ? (
        <p className="text-xs text-muted-foreground">
          Nenhum tópico cadastrado para esta matéria.
        </p>
      ) : (
        <ul className="space-y-2">
          {topics.map((topic) => {
            const showErrors = expandedErrorTopicId === topic.id;
            return (
              <li
                key={topic.id}
                className="space-y-3 rounded-lg border border-border px-3 py-2 text-sm"
              >
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="flex min-w-0 flex-1 items-center gap-2.5">
                    <input
                      type="checkbox"
                      checked={topic.completed}
                      disabled={busy}
                      aria-label={`Marcar ${topic.name} como concluído`}
                      onChange={() => void handleToggle(topic.id)}
                      className="size-4 rounded border-input accent-primary"
                    />
                    <span
                      className={cn(
                        "truncate",
                        topic.completed && "text-muted-foreground line-through",
                      )}
                    >
                      {topic.name}
                    </span>
                  </div>

                  <div className="flex flex-wrap items-center gap-1">
                    <Button asChild size="sm" variant="ghost" className="h-7 px-2 text-xs">
                      <Link
                        to={`/foco?topicId=${topic.id}`}
                        title={`Estudar ${topic.name}`}
                      >
                        <Play className="size-3" aria-hidden="true" />
                        Estudar
                      </Link>
                    </Button>

                    <Button
                      type="button"
                      size="sm"
                      variant={showErrors ? "secondary" : "ghost"}
                      className="h-7 px-2 text-xs"
                      aria-label={`Caderno de erros: ${topic.name}`}
                      aria-expanded={showErrors}
                      onClick={() =>
                        setExpandedErrorTopicId((prev) => (prev === topic.id ? null : topic.id))
                      }
                    >
                      <BookMarked className="size-3" aria-hidden="true" />
                      Erros
                    </Button>

                    {isSafeExternalUrl(topic.externalQuestionsUrl) && (
                      <a
                        href={topic.externalQuestionsUrl}
                        target="_blank"
                        rel="noopener noreferrer"
                        aria-label={`Abrir caderno de questões: ${topic.name}`}
                        className="inline-flex items-center gap-1 rounded-md px-2 py-1 text-xs font-medium text-primary hover:bg-accent"
                      >
                        Caderno
                        <ExternalLink className="size-3" aria-hidden="true" />
                      </a>
                    )}

                    <Button
                      type="button"
                      size="icon"
                      variant="ghost"
                      className="size-7"
                      aria-label={`Editar ${topic.name}`}
                      disabled={busy}
                      onClick={() => openEditForm(topic)}
                    >
                      <Pencil className="size-3.5" aria-hidden="true" />
                    </Button>

                    {confirmDeleteId === topic.id ? (
                      <div
                        role="group"
                        aria-label="Confirmar exclusão do tópico"
                        className="flex items-center gap-1"
                      >
                        <Button
                          type="button"
                          size="sm"
                          variant="destructive"
                          className="h-7 px-2 text-xs"
                          disabled={busy}
                          onClick={() => void handleDelete(topic.id)}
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
                        aria-label={`Excluir ${topic.name}`}
                        disabled={busy}
                        onClick={() => setConfirmDeleteId(topic.id)}
                      >
                        <Trash2 className="size-3.5" aria-hidden="true" />
                      </Button>
                    )}
                  </div>
                </div>

                {showErrors && (
                  <TopicErrorNotesPanel topicId={topic.id} topicName={topic.name} />
                )}
              </li>
            );
          })}
        </ul>
      )}
    </section>
  );
}
