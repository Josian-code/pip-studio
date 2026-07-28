import { computed, nextTick, ref, type Ref } from "vue";

import { getAssistantHistory, streamAssistant } from "../api";
import type { AssistantCard, AssistantHistoryEntry, AssistantHistoryItem } from "../api";

type AssistantChatRecord = Record<string, unknown>;

export interface AssistantChatTurn {
  id: string | number;
  text: string;
  statusMessages: string[];
  assistantText: string;
  cards: AssistantCard[];
  loading: boolean;
  error: string;
}

function isRecord(value: unknown): value is AssistantChatRecord {
  return value !== null && typeof value === "object";
}

function errorMessage(error: unknown, fallback: string) {
  return error instanceof Error ? error.message || fallback : fallback;
}

function isAbortError(error: unknown) {
  return isRecord(error) && error["name"] === "AbortError";
}

function normalizeHistoryItem(item: AssistantHistoryItem): AssistantChatTurn {
  return {
    id: `history-${item.id}`,
    text: String(item.userMessage || ""),
    statusMessages: [],
    assistantText: String(item.assistantText || ""),
    cards: Array.isArray(item.cards) ? item.cards : [],
    loading: false,
    error: item.status === "failed" ? "这次问答没有完整结束。" : "",
  };
}

function summarizeCard(card: AssistantCard | null | undefined): string {
  const parts = [card?.title, card?.desc, card?.["body"]];
  if (Array.isArray(card?.items)) {
    parts.push(...card.items.slice(0, 4).map((item) => String(item["title"] || item["desc"] || "")));
  }
  return parts.filter(Boolean).join("；");
}

export function useAssistantChatRuntime() {
  const commandText = ref("");
  const conversation: Ref<AssistantChatTurn[]> = ref([]);
  const assistantBodyRef: Ref<HTMLElement | null> = ref(null);
  const assistantStreaming = ref(false);
  const historyLoaded = ref(false);

  let messageSeq = 0;
  let assistantAbortController: AbortController | null = null;

  const hasConversation = computed(() => conversation.value.length > 0);

  function scrollToBottom() {
    nextTick(() => {
      if (!assistantBodyRef.value) return;
      assistantBodyRef.value.scrollTop = assistantBodyRef.value.scrollHeight;
    });
  }

  function assistantHistory(): AssistantHistoryEntry[] {
    const history: AssistantHistoryEntry[] = [];
    for (const turn of conversation.value.slice(-6)) {
      history.push({ role: "user", content: turn.text });
      const assistantContent = [turn.assistantText, ...(turn.cards || []).map(summarizeCard)].filter(Boolean).join("；");
      if (assistantContent) {
        history.push({ role: "assistant", content: assistantContent });
      }
    }
    return history;
  }

  async function loadAssistantHistory() {
    if (historyLoaded.value) return;
    historyLoaded.value = true;
    try {
      const result = await getAssistantHistory(20);
      const items = Array.isArray(result.items) ? result.items : [];
      conversation.value = items.map(normalizeHistoryItem);
      messageSeq = items.reduce((maxId, item) => Math.max(maxId, Number(item.id) || 0), messageSeq);
      scrollToBottom();
    } catch {
      conversation.value = [];
    }
  }

  async function sendCommand(text: unknown = commandText.value) {
    const raw = String(text || "").trim();
    if (!raw || assistantStreaming.value) return;

    const turn: AssistantChatTurn = {
      id: ++messageSeq,
      text: raw,
      statusMessages: [],
      assistantText: "",
      cards: [],
      loading: true,
      error: "",
    };

    const history = assistantHistory();
    conversation.value.push(turn);
    commandText.value = "";
    scrollToBottom();

    assistantAbortController?.abort();
    assistantAbortController = new AbortController();
    assistantStreaming.value = true;

    try {
      await streamAssistant(
        {
          message: raw,
          history,
        },
        {
          signal: assistantAbortController.signal,
          onEvent(event) {
            const payload = isRecord(event) ? event : {};
            const type = String(payload["type"] || "");
            if (type === "status" && payload["text"]) {
              turn.statusMessages.push(String(payload["text"]));
            } else if (type === "delta" && payload["text"]) {
              turn.assistantText += String(payload["text"]);
            } else if (type === "card" && payload["card"]) {
              turn.cards.push(payload["card"] as AssistantCard);
            } else if (type === "error") {
              turn.error = String(payload["message"] || "智能问答处理失败");
            } else if (type === "done") {
              turn.loading = false;
            }
            scrollToBottom();
          },
        }
      );
    } catch (error) {
      if (!isAbortError(error)) {
        turn.error = errorMessage(error, "智能问答处理失败");
      }
    } finally {
      turn.loading = false;
      assistantStreaming.value = false;
      assistantAbortController = null;
      scrollToBottom();
    }
  }

  function dispose() {
    assistantAbortController?.abort();
    assistantAbortController = null;
  }

  return {
    assistantBodyRef,
    assistantStreaming,
    commandText,
    conversation,
    dispose,
    hasConversation,
    loadAssistantHistory,
    sendCommand,
  };
}
