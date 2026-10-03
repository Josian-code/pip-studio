import { computed, nextTick, ref, type Ref } from "vue";
import type { LocationQueryRaw, RouteLocationRaw } from "vue-router";

import { clearAssistantHistory, getAssistantHistory, streamAssistant } from "@/features/agent/assistant";
import type { AssistantHistoryItem } from "@/features/agent/assistant";
import { normalizeAssistantTurn, summarizeAssistantCard } from "../../lib/dashboardDisplay";
import type { AssistantCard } from "../../lib/dashboardDisplay";
import type { HomeRecord } from "../state";
import { appendQuery } from "@/shared/lib/query";

type DashboardAssistantRecord = HomeRecord;
type HomeRouteQuery = HomeRecord;

interface AssistantTurn {
  id: string | number;
  text: unknown;
  statusMessages: unknown[];
  assistantText: string;
  cards: AssistantCard[];
  loading: boolean;
  error: string;
}

interface AssistantHistoryEntry {
  role: "user" | "assistant";
  content: string;
}

interface RouteLike {
  path?: string | undefined;
  query?: HomeRouteQuery | undefined;
}

interface RouterLike {
  replace?: ((to: RouteLocationRaw) => unknown) | undefined;
}

interface NotifyLike {
  error?: ((message: string) => void) | undefined;
  warning?: ((message: string) => void) | undefined;
}

interface DashboardAssistantOptions {
  route?: RouteLike | undefined;
  router?: RouterLike | undefined;
  notify?: NotifyLike | undefined;
  openPath?: ((path: unknown) => void) | undefined;
}

function isRecord(value: unknown): value is DashboardAssistantRecord {
  return value !== null && typeof value === "object";
}

function asRecord(value: unknown): DashboardAssistantRecord {
  return isRecord(value) ? value : {};
}

function getErrorMessage(error: unknown, fallback: string) {
  if (!isRecord(error)) return fallback;
  return String(error["message"] || fallback);
}

function isAbortError(error: unknown) {
  return isRecord(error) && error["name"] === "AbortError";
}

export function actionPath(action: DashboardAssistantRecord) {
  const key = String(action["actionKey"] || "");
  const title = String(action["title"] || "");

  const withQuery = (path: string, values: Record<string, string>) => appendQuery(path, values);

  switch (key) {
    case "openDrafts":
      return "/drafts";
    case "openIdeas":
      return "/ideas";
    case "openRecords":
      return "/publish";
    case "openSettings":
      return "/settings";
    case "openAiReducer":
      return "/drafts?tool=ai-reducer";
    case "openTasks":
      return "/tasks";
    case "createArticle":
      return withQuery("/creation", { launchMode: "general", launchMethod: "independent", launchContentType: "article" });
    case "createArticleFromHotspot":
      return withQuery("/creation", { launchMode: "general", launchMethod: "inspiration", launchContentType: "article" });
    case "createArticleFromTitle":
      return withQuery("/creation", { launchMode: "general", launchMethod: "independent", launchContentType: "article",
        ...(title.trim().length <= 8000 && title.trim() ? { launchIntent: title.trim() } : {}) });
    case "createStickerFromTitle":
      return withQuery("/creation", { launchMode: "general", launchMethod: "independent", launchContentType: "image",
        ...(title.trim().length <= 8000 && title.trim() ? { launchIntent: title.trim() } : {}) });
    case "editArticle":
      return action["articleId"] ? withQuery("/articles/edit", { contentItemId: String(action["articleId"]) }) : "";
    case "viewArticlePublish":
      return action["articleId"]
        ? withQuery("/publish", { contentItemId: String(action["articleId"]), mode: "view" })
        : "";
    default:
      return "";
  }
}

function asLocationQueryRaw(query: HomeRouteQuery): LocationQueryRaw {
  const result: LocationQueryRaw = {};
  for (const [key, value] of Object.entries(query)) {
    if (value == null) continue;
    if (Array.isArray(value)) {
      result[key] = value.map((item) => (item == null ? null : String(item)));
      continue;
    }
    if (typeof value === "string" || typeof value === "number") {
      result[key] = value;
    }
  }
  return result;
}

export function useDashboardAssistant(options: DashboardAssistantOptions = {}) {
  const route = options.route;
  const router = options.router;
  const notify = options.notify || {};
  const openPath = options.openPath || (() => {});

  const commandText = ref("");
  const conversation: Ref<AssistantTurn[]> = ref([]);
  const assistantBodyRef: Ref<HTMLElement | null> = ref(null);
  const composerInputRef: Ref<HTMLTextAreaElement | null> = ref(null);
  const sessionConversationStarted = ref(false);
  const assistantStreaming = ref(false);

  let messageSeq = 0;
  let assistantAbortController: AbortController | null = null;

  const chatStarted = computed(() => sessionConversationStarted.value && conversation.value.length > 0);

  function resizeComposer() {
    const textarea = composerInputRef.value;
    if (!textarea) return;
    const minHeight = chatStarted.value ? 30 : 82;
    const maxHeight = chatStarted.value ? 112 : 152;
    textarea.style.height = "auto";
    const nextHeight = Math.max(minHeight, Math.min(textarea.scrollHeight, maxHeight));
    textarea.style.height = `${nextHeight}px`;
    textarea.style.overflowY = textarea.scrollHeight > maxHeight ? "auto" : "hidden";
  }

  function scrollAssistantToBottom() {
    nextTick(() => {
      if (assistantBodyRef.value) {
        assistantBodyRef.value.scrollTop = assistantBodyRef.value.scrollHeight;
      }
    });
  }

  async function loadAssistantHistory() {
    try {
      const result = await getAssistantHistory(20);
      const items = Array.isArray(result.items) ? result.items : [];
      conversation.value = items.map((item) => normalizeAssistantTurn(item as AssistantHistoryItem) as AssistantTurn);
      sessionConversationStarted.value = conversation.value.length > 0;
      messageSeq = items.reduce((maxId, item) => Math.max(maxId, Number(asRecord(item)["id"]) || 0), messageSeq);
      scrollAssistantToBottom();
    } catch {
      conversation.value = [];
      sessionConversationStarted.value = false;
    }
  }

  function assistantHistory() {
    const history: AssistantHistoryEntry[] = [];
    for (const turn of conversation.value.slice(-6)) {
      history.push({ role: "user", content: String(turn.text || "") });
      const assistantContent = [turn.assistantText, ...(turn.cards || []).map(summarizeAssistantCard)]
        .filter(Boolean)
        .join("；");
      if (assistantContent) {
        history.push({ role: "assistant", content: assistantContent });
      }
    }
    return history;
  }

  function fillCommand(text: unknown, shouldSend = true) {
    commandText.value = String(text || "");
    window.scrollTo({ top: 0, behavior: "smooth" });
    nextTick(() => resizeComposer());
    if (shouldSend) {
      nextTick(() => sendCommand(text));
    }
  }

  async function startNewChat() {
    assistantAbortController?.abort();
    conversation.value = [];
    commandText.value = "";
    sessionConversationStarted.value = false;
    nextTick(() => resizeComposer());
    try {
      await clearAssistantHistory();
    } catch (error) {
      notify.error?.(getErrorMessage(error, "新聊天创建失败"));
    }
  }

  async function consumeNewChatRoute() {
    await startNewChat();
    if (!route?.query?.["newChat"]) return;
    const nextQuery = { ...route.query };
    delete nextQuery["newChat"];
    router?.replace?.({ path: route.path || "/dashboard", query: asLocationQueryRaw(nextQuery) });
  }

  async function sendCommand(text: unknown = commandText.value) {
    const raw = String(text || "").trim();
    if (!raw) return;
    if (assistantStreaming.value) {
      notify.warning?.("上一条还在处理，请稍等。");
      return;
    }
    const history = assistantHistory();
    const turn: AssistantTurn = {
      id: ++messageSeq,
      text: raw,
      statusMessages: [] as unknown[],
      assistantText: "",
      cards: [] as AssistantCard[],
      loading: true,
      error: "",
    };
    conversation.value.push(turn);
    sessionConversationStarted.value = true;
    commandText.value = "";
    nextTick(() => resizeComposer());
    scrollAssistantToBottom();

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
            const payload = asRecord(event);
            const type = String(payload["type"] || "");
            if (type === "status" && payload["text"]) {
              turn.statusMessages.push(payload["text"]);
            } else if (type === "delta" && payload["text"]) {
              turn.assistantText += String(payload["text"]);
            } else if (type === "card" && payload["card"]) {
              turn.cards.push(payload["card"] as AssistantCard);
            } else if (type === "error") {
              turn.error = String(payload["message"] || "智能问答处理失败");
            } else if (type === "done") {
              turn.loading = false;
            }
            scrollAssistantToBottom();
          },
        }
      );
    } catch (error) {
      if (!isAbortError(error)) {
        turn.error = getErrorMessage(error, "智能问答处理失败");
      }
    } finally {
      turn.loading = false;
      assistantStreaming.value = false;
      assistantAbortController = null;
      scrollAssistantToBottom();
    }
  }

  function runIntentAction(item: unknown) {
    const action = asRecord(item);
    if (action["command"]) {
      fillCommand(action["command"], true);
      return;
    }
    const url = action["url"] || action["path"];
    if (url) {
      openPath(url);
      return;
    }
    const path = actionPath(action);
    if (path) {
      openPath(path);
    }
  }

  function dispose() {
    assistantAbortController?.abort();
    assistantAbortController = null;
  }

  return {
    assistantBodyRef,
    assistantStreaming,
    chatStarted,
    commandText,
    composerInputRef,
    consumeNewChatRoute,
    conversation,
    dispose,
    fillCommand,
    loadAssistantHistory,
    resizeComposer,
    runIntentAction,
    sendCommand,
    sessionConversationStarted,
    startNewChat,
  };
}
