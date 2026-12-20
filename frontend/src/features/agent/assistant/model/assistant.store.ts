import { computed, reactive, ref } from "vue";
import { defineStore } from "pinia";
import { useTaskFeedStore } from "@/features/execution/task/model";
import { desktopAssistant } from "./desktop";
import { appMessage } from "@/shared/lib/notification";
import { prepareContentEdit, recoverContentEdit, adoptContentEdit } from "@/features/content/creation/api";
import type { ContentEdit, ContentRevisionWorkspace } from "@/features/content/creation/api";
import { clearAssistantHistory, getAssistantHistory, getProviders, getTurn,
  listConversations, quoteChat, savePreference, stopTurn, streamAssistant } from "../api";
import type { AssistantCard, ChatQuote, Provider, Providers, Reference, Selection, SendPayload, Session, StreamFrame, Target, Turn } from "../api";

export const names: Record<Provider, string> = {
  agentscope: "AgentScope", codex: "Codex", claude: "Claude Code", deepseek: "DeepSeek Harness",
};
export type Choice = "once" | "session" | "default";

interface Thread {
  session: Session;
  draft: string;
  refs: Reference[];
  selection: Selection | undefined;
  once: Target | null;
  shortcut: { key: string; message: string } | null;
  turns: Turn[];
  more: boolean;
  loading: boolean;
  sending: boolean;
  error: string;
  retry: SendPayload | null;
  canRetry: boolean;
  editedTarget: boolean;
}
interface Preview {
  thread: Thread;
  payload: SendPayload;
  quote: ContentEdit | null;
  model: ChatQuote | null;
  label: string;
}
interface Editor {
  contentItemId: string;
  ready: (baseBodyId: string, hash: string) => boolean;
  apply: (head: ContentRevisionWorkspace) => void;
  lock: (locked: boolean) => void;
}
const platform: Target = { provider: "agentscope", deviceId: null };
const emptySession = (target: Target = platform): Session => ({ sessionId: null, title: "新对话", target,
  updatedAt: "", version: 0, status: "" });
function thread(session: Session = emptySession()): Thread {
  return reactive({ session, draft: "", refs: [], selection: undefined, once: null, shortcut: null,
    turns: [], more: false, loading: false, sending: false, error: "", retry: null, canRetry: false, editedTarget: false });
}
function isRunning(turn: Turn) {
  return ["running", "stopping", "sending"].includes(turn.status);
}
function failure(error: unknown, fallback = "操作未完成，请稍后重试") {
  return error instanceof Error && error.message ? error.message : fallback;
}
function clone<T>(value: T): T {
  return JSON.parse(JSON.stringify(value)) as T;
}
function same(a: Target, b: Target) {
  return a.provider === b.provider && a.deviceId === b.deviceId;
}

export const useAssistantStore = defineStore("assistant", () => {
  const workspaceId = ref("");
  const taskFeed = useTaskFeedStore();
  const active = ref<Thread>(thread());
  const conversations = ref<Session[]>([]);
  const drafts = ref<Thread[]>([]);
  const preference = ref<Session>(emptySession());
  const moreSessions = ref(false);
  const providers = ref<Providers | null>(null);
  const providerError = ref("");
  const preview = ref<Preview | null>(null);
  const focusRequest = ref(0);
  const canWrite = ref(false);
  const choosing = ref(false);
  const adopting = ref(false);
  const loading = ref(false);
  const historyError = ref("");
  const current = computed(() => active.value.once || active.value.session.target);
  const running = computed(() => active.value.turns.find(isRunning));
  const busy = computed(() => Boolean(running.value || active.value.sending || active.value.loading ||
    loading.value || choosing.value || adopting.value));
  const sessions = reactive(new Map<string, Thread>());
  const streams = new Map<string, AbortController>();
  const polls = new Map<string, ReturnType<typeof setTimeout>>();
  let owner = "";
  const identityVersion = ref(0);
  let epoch = 0;
  let listing = 0;
  let detecting = 0;
  let editor: Editor | null = null;
  let approvedConfiguration = "";
  let fresh = thread();

  function label(target: Target) {
    const device = providers.value?.devices.find((item) => item.deviceId === target.deviceId);
    return target.deviceId ? (device?.name || "已选电脑") + " · " + names[target.provider] : "平台 · AgentScope";
  }

  function ready(target: Target) {
    if (!target.deviceId) return Boolean(providers.value?.platformModel);
    return Boolean(providers.value?.devices.some((device) => device.deviceId === target.deviceId &&
      device.online && !device.refreshing && device.agents.some((a) => a.provider === target.provider && a.status === "ready")));
  }

  async function detect() {
    if (!workspaceId.value) return;
    const seq = ++detecting;
    try {
      const result = await getProviders(workspaceId.value);
      if (seq !== detecting) return;
      providers.value = result;
      providerError.value = "";
    } catch (error) {
      if (seq === detecting) providerError.value = failure(error, "无法查询连接状态");
    }
  }

  function remember(session: Session) {
    if (conversations.value.some(item => item.sessionId === session.sessionId && item.version > session.version)) return;
    conversations.value = [session, ...conversations.value.filter(item => item.sessionId !== session.sessionId)]
      .sort((a,b) => b.updatedAt.localeCompare(a.updatedAt));
  }

  async function list(more = false) {
    if (!workspaceId.value) return;
    const seq = ++listing;
    try {
      const result = await listConversations(workspaceId.value, more ? conversations.value.length : 0);
      if (seq !== listing) return;
      if (result.preference.version >= preference.value.version) preference.value = result.preference;
      moreSessions.value = result.hasMore;
      const items = more ? [...conversations.value, ...result.items] : result.items;
      conversations.value = Array.from(new Map(items.map(s => {
        const own = s.sessionId && sessions.get(s.sessionId)?.session;
        return [s.sessionId, own && own.version > s.version ? own : s];
      })).values());
      historyError.value = "";
    } catch (error) {
      if (seq === listing) historyError.value = failure(error, "无法加载对话");
    }
  }

  /** 身份、空间、权限变化时立即撤下旧内容，异步回调必须持有原代次。 */
  async function bind(user: string, space: string, permissions: string[]) {
    const next = user && space ? JSON.stringify([user, space, [...permissions].sort()]) : "";
    if (owner === next) return;
    if (owner) void desktopAssistant()?.postMessage("pause").catch(() => {});
    owner = next;
    const stamp = ++epoch;
    identityVersion.value = epoch;
    ++listing;
    ++detecting;
    for (const controller of streams.values()) controller.abort();
    for (const timer of polls.values()) clearTimeout(timer);
    polls.clear();
    streams.clear();
    sessions.clear();
    preview.value = null;
    conversations.value = [];
    drafts.value = [];
    preference.value = emptySession();
    moreSessions.value = false;
    choosing.value = false;
    adopting.value = false;
    loading.value = false;
    providers.value = null;
    historyError.value = "";
    providerError.value = "";
    editor = null;
    approvedConfiguration = "";
    fresh = thread();
    active.value = fresh;
    canWrite.value = Boolean(owner && permissions.includes("content.write"));
    workspaceId.value = owner && permissions.includes("content.read") ? space : "";
    if (!workspaceId.value) return;
    loading.value = true;
    const initial = fresh;
    void detect();
    await list();
    if (stamp !== epoch) return;
    loading.value = false;
    if (!fresh.editedTarget && !fresh.session.sessionId) fresh.session.target = preference.value.target;
    const recent = conversations.value[0];
    if (recent && active.value === initial && !initial.draft && !initial.refs.length && !initial.selection) {
      await open(recent);
    }
  }

  function saveDraft() {
    const chat = active.value;
    if (chat.session.sessionId) return;
    drafts.value = drafts.value.filter(d => d !== chat);
    if (chat.draft.trim() || chat.refs.length || chat.selection || chat.sending) drafts.value.unshift(chat);
  }

  function blank() {
    saveDraft();
    preview.value = null;
    fresh = thread(emptySession(preference.value.target));
    active.value = fresh;
    focusRequest.value++;
  }

  function resumeDraft(chat: Thread) {
    if (!drafts.value.includes(chat)) return;
    saveDraft();
    drafts.value = drafts.value.filter(d => d !== chat);
    fresh = chat;
    active.value = chat;
    preview.value = null;
    focusRequest.value++;
  }

  function hasDraft(sessionId: string | null) {
    const chat = sessionId && sessions.get(sessionId);
    return Boolean(chat && (chat.draft.trim() || chat.refs.length || chat.selection));
  }

  async function open(session: Session, older = false) {
    if (!session.sessionId) return;
    const id = session.sessionId;
    const chat = sessions.get(id) || thread(session);
    sessions.set(id, chat);
    if (!older) {
      saveDraft();
      active.value = chat;
      preview.value = null;
    }
    if (chat.loading || chat.sending) return;
    if (!older && (chat.retry || chat.turns.some(isRunning))) {
      const request = chat.retry?.requestId || chat.turns.find(isRunning)?.requestId;
      if (request) await reconcile(chat, request);
      return;
    }
    const stamp = epoch;
    chat.loading = true;
    chat.error = "";
    try {
      const history = await getAssistantHistory(workspaceId.value, id, older ? chat.turns[0]?.turnSeq : undefined);
      if (stamp !== epoch || sessions.get(id) !== chat) return;
      if (history.session.version >= chat.session.version) chat.session = history.session;
      chat.turns = older ? [...history.items, ...chat.turns] : history.items;
      chat.more = history.hasMore;
      for (const turn of history.items) if (isRunning(turn)) follow(chat, turn.requestId);
    } catch (error) {
      chat.error = failure(error, "无法加载这段对话");
    } finally {
      chat.loading = false;
    }
  }

  async function clear() {
    const chat = active.value;
    const id = chat.session.sessionId;
    if (!id || busy.value) return;
    const stamp = epoch;
    chat.loading = true;
    try {
      await clearAssistantHistory(workspaceId.value, id);
      if (stamp !== epoch) return;
      ++listing;
      sessions.delete(id);
      conversations.value = conversations.value.filter(item => item.sessionId !== id);
      if (active.value === chat) blank();
    } catch (error) {
      chat.error = failure(error);
    } finally {
      chat.loading = false;
    }
  }

  async function choose(target: Target, scope: Choice) {
    const chat = active.value;
    if (choosing.value || (chat.sending && !chat.turns.some(t => t.status === "running")) || chat.loading || loading.value || !canWrite.value) return false;
    const stamp = epoch;
    choosing.value = true;
    try {
      if (scope === "default") {
        const next = await savePreference(workspaceId.value, preference.value, target);
        if (stamp !== epoch) return false;
        preference.value = next;
        if (!fresh.session.sessionId && !fresh.editedTarget && !fresh.draft && !fresh.refs.length && !fresh.selection)
          fresh.session.target = target;
      } else if (scope === "once") {
        chat.once = target;
      } else {
        if (chat.session.sessionId) {
          const next = await savePreference(workspaceId.value, chat.session, target);
          if (stamp !== epoch) return false;
          chat.session = next;
          remember(next);
        } else {
          chat.session.target = target;
          chat.editedTarget = true;
        }
        chat.once = null;
      }
      return true;
    } catch (error) {
      if (stamp === epoch) {
        appMessage.error(failure(error));
        if (scope === "session" && chat.session.sessionId) await refreshSession(chat);
        else if (scope === "default") await list();
      }
      return false;
    } finally {
      if (stamp === epoch) choosing.value = false;
    }
  }

  async function refreshSession(chat: Thread) {
    const stamp = epoch;
    const id = chat.session.sessionId;
    if (!id) return;
    try {
      const result = await getAssistantHistory(workspaceId.value, id);
      if (stamp !== epoch || sessions.get(id) !== chat || chat.session.version > result.session.version) return;
      chat.session = result.session;
      remember(result.session);
    } catch {
      if (stamp === epoch) chat.error = "未能同步最新对话，请重新查询";
    }
  }

  function fill(text: string, key?: string) {
    active.value.draft = text;
    active.value.shortcut = key ? { key, message: text } : null;
    focusRequest.value++;
  }

  function appendInstruction(command: string) {
    const { draft, selection } = active.value;
    const next = draft.trim() ? draft + "\n" + command : command;
    const limit = selection ? 1000 : 8000;
    if (next.length > limit) {
      appMessage.warning(`已有输入和新要求合计不能超过 ${limit} 字`);
      return;
    }
    fill(next);
  }

  const referenceRoom = computed(() => 24000 - active.value.refs.reduce((n,r) => n + r.text.length, 0));

  function cite(ref: Reference) {
    const chat = active.value;
    if (!workspaceId.value || !ref.text.trim()) return false;
    const existing = chat.refs.find(item => item.kind === ref.kind && item.id === ref.id);
    if (existing) {
      if (existing.text !== ref.text) {
        appMessage.warning("这份资料已有更新，请先移除原引用再添加");
        return false;
      }
      focusRequest.value++;
      return true;
    }
    if (chat.selection || chat.refs.length >= 8 || ref.text.length > referenceRoom.value) {
      appMessage.warning(chat.selection ? "请先移除改稿选区" : "最多引用 8 份资料，合计不超过 24000 字");
      return false;
    }
    chat.refs.push(ref);
    focusRequest.value++;
    return true;
  }

  function edit(selection: Selection, instruction: string) {
    const chat = active.value;
    if (!canWrite.value || !workspaceId.value) return false;
    if (chat.refs.length || chat.selection) {
      appMessage.warning("请先移除助手里现有的选区和引用，再添加改稿选区");
      return false;
    }
    const draft = chat.draft.trim();
    const next = draft && instruction && draft !== instruction.trim() ? draft + "\n" + instruction : draft || instruction;
    if (!selection.selectedText.trim() || selection.selectedText.length > 24000 || next.length > 1000) {
      appMessage.warning("请选择 24000 字以内的正文，已有输入和改稿要求合计不超过 1000 字");
      return false;
    }
    chat.selection = clone(selection);
    fill(next || "请润色这段文字，保留事实和原意。");
    return true;
  }

  function continueEdit(card: AssistantCard) {
    const chat = active.value;
    if (!card.selection || !card.candidateId || !card.replacement || card.adopted || !canWrite.value || busy.value) return;
    if (chat.selection || chat.refs.length) {
      appMessage.warning("请先移除当前选区和引用，再继续修改这版候选");
      return;
    }
    if (card.replacement.length > 24000 || chat.draft.trim().length > 1000) {
      appMessage.warning("选区改写支持 1000 字以内的要求和 24000 字以内的候选");
      return;
    }
    if (edit(card.selection, chat.draft || "沿用上一版候选，")) {
      chat.refs = [{kind:"candidate",id:card.candidateId,label:"上一版候选",text:card.replacement}];
    }
  }

  function removeSelection() {
    active.value.selection = undefined;
    active.value.refs = active.value.refs.filter(ref => ref.kind !== "candidate");
  }

  function connectEditor(handle: Editor) {
    editor = handle;
    return () => { if (editor === handle) editor = null; };
  }

  async function adopt(card: AssistantCard) {
    if (card.adopted || adopting.value || !canWrite.value || !card.candidateId || !card.documentHash || !card.baseItemVersion) return;
    const host = editor?.contentItemId === card.contentItemId ? editor : null;
    if (host && !host.ready(card.baseBodyId || "", card.baseBodyHash || "")) {
      appMessage.warning("原稿有更新或尚未保存，请先核对最新版");
      return;
    }
    const stamp = epoch;
    adopting.value = true;
    host?.lock(true);
    try {
      const head = await adoptContentEdit({ workspaceId: workspaceId.value, candidateId: card.candidateId,
        expectedDocumentHash: card.documentHash, expectedItemVersion: card.baseItemVersion });
      if (stamp !== epoch) return;
      if (host && editor === host) host.apply(head);
      card.adopted = true;
      appMessage.success("已采用到工作稿");
    } catch (error) {
      if (stamp === epoch) appMessage.error(failure(error, "请核对原稿版本后再采用"));
    } finally {
      host?.lock(false);
      if (stamp === epoch) adopting.value = false;
    }
  }
  function follow(chat: Thread, request: string, attempt = 0) {
    if (!request || polls.has(request) || !chat.turns.some(t => t.requestId === request && isRunning(t))) return;
    const stamp = epoch;
    const timer = setTimeout(async () => {
      if (epoch !== stamp) return;
      try {
        const row = await getTurn(workspaceId.value, request);
        if (stamp !== epoch) return;
        apply(chat, row);
        if (!isRunning(row)) return;
        attempt = 0;
      } catch (error) {
        if (stamp !== epoch) return;
        if (++attempt >= 5) {
          chat.error = failure(error, "连接中断，请查询原请求");
          return;
        }
      } finally {
        if (stamp === epoch) polls.delete(request);
      }
      follow(chat, request, attempt);
    }, Math.min(15000, 1600 * (attempt + 1)));
    polls.set(request, timer);
  }

  function attach(chat: Thread, session: Session) {
    if (!session.sessionId) return;
    if (!chat.session.sessionId) ++listing;
    sessions.set(session.sessionId, chat);
    drafts.value = drafts.value.filter(d => d !== chat);
    if (fresh === chat) fresh = thread(emptySession(preference.value.target));
    chat.session = session;
    remember(session);
  }

  function apply(chat: Thread, item: Turn, session = item.session) {
    const id = chat.session.sessionId;
    if (id && (sessions.get(id) !== chat || (item.sessionId && item.sessionId !== id) ||
        (session && session.sessionId !== id))) return;
    const index = chat.turns.findIndex(t => t.requestId === item.requestId);
    const old = chat.turns[index];
    if (old && (!isRunning(old) || (old.status === "stopping" && item.status === "running"))) return;
    if (session && session.version >= chat.session.version) {
      chat.session = session;
      remember(session);
    }
    if (item.jobId && chat.turns[index]?.status !== item.status) taskFeed.changed(workspaceId.value);
    if (index === -1) chat.turns.push(item);
    else if (isRunning(chat.turns[index]!)) chat.turns.splice(index, 1, item);
    if (!isRunning(item)) {
      if (polls.has(item.requestId)) clearTimeout(polls.get(item.requestId));
      polls.delete(item.requestId);
      if (!session) {
        chat.session.status = item.status;
        void refreshSession(chat);
      }
    }
    chat.error = "";
  }

  async function reconcile(chat: Thread, requestId: string) {
    if (chat.loading) return;
    const stamp = epoch;
    chat.loading = true;
    try {
      const item = await getTurn(workspaceId.value, requestId);
      if (stamp !== epoch) return;
      if (chat.retry?.requestId === requestId) consume(chat, chat.retry);
      if (!chat.session.sessionId && item.sessionId) {
        attach(chat, item.session || { ...chat.session, sessionId: item.sessionId, title: item.userMessage.slice(0,32) });
        if (!item.session && isRunning(item)) void refreshSession(chat);
      }
      apply(chat, item);
      if (isRunning(item)) follow(chat, requestId);
    } catch (error) {
      if (stamp !== epoch) return;
      if (chat.retry?.requestId === requestId && error instanceof Error && "code" in error && Number(error.code) === 19003) {
        chat.canRetry = true;
        chat.error = "还未查到这次发送。可再次发送，将沿用同一请求编号，避免重复执行。";
      } else chat.error = failure(error, "未能查到原请求，请稍后再查");
    } finally {
      chat.loading = false;
    }
  }

  async function check() {
    const request = running.value?.requestId || active.value.retry?.requestId;
    if (request) await reconcile(active.value, request);
    else if (active.value.session.sessionId) await open(active.value.session);
    else await list();
  }

  async function stop() {
    const chat = active.value;
    const turn = running.value;
    if (!turn || turn.status === "sending" || turn.status === "stopping") return;
    const stamp = epoch;
    try {
      const item = await stopTurn(workspaceId.value, turn.requestId);
      if (stamp !== epoch) return;
      apply(chat, item);
      if (isRunning(item)) follow(chat, item.requestId);
      else streams.get(turn.requestId)?.abort();
    } catch (error) {
      chat.error = failure(error, "停止结果待确认，请查询原请求");
    }
  }

  function matches(chat: Thread, payload: SendPayload) {
    return chat.draft.trim() === payload.message && same(chat.once || chat.session.target, payload.target)
      && JSON.stringify(chat.refs) === JSON.stringify(payload.contextRefs)
      && JSON.stringify(chat.selection) === JSON.stringify(payload.selection);
  }

  function consume(chat: Thread, payload: SendPayload) {
    if (matches(chat, payload)) {
      chat.draft = "";
      chat.refs = [];
      chat.selection = undefined;
      chat.shortcut = null;
    }
    if (!payload.shortcut && chat.once && same(chat.once,payload.target)) chat.once = null;
    chat.retry = null;
    chat.canRetry = false;
  }

  async function prepare() {
    const chat = active.value;
    if (!chat.draft.trim() || !canWrite.value || busy.value || preview.value) return;
    const stamp = epoch;
    const shortcut = !chat.selection && !chat.refs.length && chat.shortcut?.message === chat.draft ? chat.shortcut.key : undefined;
    const payload: SendPayload = clone({
      workspaceId: workspaceId.value, sessionId: chat.session.sessionId, requestId: crypto.randomUUID(),
      message: chat.draft.trim(), confirmed: false, target: current.value, rememberTarget: !chat.once,
      ...(!chat.session.sessionId && chat.editedTarget && (chat.once || shortcut) ? {initialTarget:chat.session.target} : {}),
      shortcut, contextRefs: chat.refs, selection: chat.selection, sessionVersion: chat.session.version,
    });
    if (chat.retry && !chat.canRetry) {
      await reconcile(chat, chat.retry.requestId);
      return;
    }
    if (chat.retry && matches(chat, chat.retry) && chat.retry.shortcut === shortcut) {
      // 服务端先比对原请求快照。重发时沿用原确认与报价，模型或资料变化由服务端拒绝。
      await submit(chat, clone(chat.retry));
      return;
    }
    chat.error = "";
    chat.sending = true;
    let quote: ContentEdit | null = null;
    let model: ChatQuote | null = null;
    try {
      if (!payload.shortcut && payload.target.deviceId) {
        await detect();
        if (stamp !== epoch || chat !== active.value) return;
        if (!ready(payload.target) || providerError.value) throw new Error("请检查这台电脑的连接和登录状态，或选择其他助手");
      }
      if (!payload.shortcut && !payload.target.deviceId && !payload.selection) {
        model = await quoteChat(payload);
        if (stamp !== epoch || chat !== active.value) return;
        payload.confirmedQuote = model.hash;
        if (providers.value) providers.value = {
          ...providers.value, platformSource: model.source, platformModel: model.model,
        };
      }
      if (payload.selection) {
        const sel = payload.selection;
        if (editor && editor.contentItemId === sel.contentItemId && !editor.ready(sel.contentBodyId, sel.expectedBodyHash)) {
          throw new Error("原稿有更新或还未保存，请重新选择要修改的文字");
        }
        if (!payload.target.deviceId) {
          try {
            const prior = payload.contextRefs.find(item => item.kind === "candidate");
            quote = await prepareContentEdit({ ...sel, workspaceId: payload.workspaceId, instruction: payload.message,
              ...(prior ? {previousCandidateId:prior.id} : {}),
              requestId: payload.requestId });
          } catch (error) {
            if (stamp !== epoch) return;
            quote = (await recoverContentEdit({ workspaceId: payload.workspaceId, requestId: payload.requestId })).edit;
            if (!quote) throw error;
          }
          payload.editCommandId = quote.commandId;
          payload.editScopeHash = quote.scopeHash;
        }
      }
      if (stamp !== epoch || chat !== active.value || !matches(chat, payload)) return;
      if (!payload.shortcut && (payload.target.deviceId || payload.selection || payload.contextRefs.length ||
          model?.source === "managed" || model?.configuration !== approvedConfiguration)) {
        preview.value = { thread: chat, payload, quote, model, label: label(payload.target) };
        return;
      }
    } catch (error) {
      chat.error = failure(error);
      return;
    } finally {
      chat.sending = false;
    }
    await submit(chat, payload);
  }

  async function confirm() {
    const reviewed = preview.value;
    preview.value = null;
    if (!reviewed || busy.value || reviewed.thread !== active.value ||
        !matches(active.value, reviewed.payload) || reviewed.payload.workspaceId !== workspaceId.value) return;
    if (reviewed.model?.source === "workspace") approvedConfiguration = reviewed.model.configuration;
    await submit(reviewed.thread, { ...reviewed.payload, confirmed: true });
  }

  async function submit(chat: Thread, payload: SendPayload) {
    const stamp = epoch;
    if (chat.sending || !canWrite.value) return;
    chat.sending = true;
    chat.retry = null;
    chat.canRetry = false;
    const controller = new AbortController();
    const key = payload.requestId;
    let accepted = false;
    let received = false;
    let rejected = "";
    const turn = reactive<Turn>({ id: key, requestId: key, userMessage: payload.message, target: payload.target, shortcut: payload.shortcut,
      references: payload.contextRefs.map(r => r.label), status: "sending", assistantText: "", cards: [] });
    try {
      streams.set(key, controller);
      chat.turns.push(turn);
      await streamAssistant(payload, {
        signal: controller.signal,
        onEvent(raw) {
          if (stamp !== epoch || !raw || typeof raw !== "object" || controller.signal.aborted) return;
          if (!("type" in raw)) {
            if ("message" in raw) rejected = String(raw.message);
            return;
          }
          const event = raw as StreamFrame;
          if (event.type === "accepted") {
            accepted = true;
            taskFeed.changed(payload.workspaceId);
            consume(chat, payload);
            turn.status = "running";
            attach(chat, event.session);
          } else if (event.type === "turn") {
            received = true;
            apply(chat, event.item, event.session);
            if (isRunning(event.item)) follow(chat, key);
          } else if (event.type === "delta") turn.assistantText += event.text;
          else if (event.type === "status") turn.progress = event.text;
          else if (event.type === "card") turn.cards.push(event.card);
          else if (event.type === "error" && event.code) rejected = event.message;
        },
      });
    } catch (error) {
      if (stamp !== epoch || controller.signal.aborted) return;
      chat.error = failure(error, "连接暂时中断，请核对原请求");
    } finally {
      if (stamp === epoch) {
        streams.delete(key);
        if (!accepted) {
          chat.turns = chat.turns.filter(t => t.requestId !== key);
          if (rejected) chat.error = rejected;
          else if (!controller.signal.aborted) {
            chat.retry = payload;
            await reconcile(chat, key);
          }
        } else if (!received && !controller.signal.aborted) {
          follow(chat, key);
        }
        chat.sending = false;
      }
    }
  }

  return { active, workspaceId, identityVersion, conversations, drafts, resumeDraft, hasDraft, moreSessions, preference, providers, providerError,
    canWrite, loading, busy, choosing, adopting, preview, focusRequest, current, running, historyError,
    bind, list, open, blank, clear, label, ready, detect, choose, fill, appendInstruction, referenceRoom, cite, edit, connectEditor, adopt,
    prepare, confirm, stop, check, continueEdit, removeSelection };
});
