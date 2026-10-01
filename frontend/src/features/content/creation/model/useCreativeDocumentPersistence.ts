import { computed, onScopeDispose, ref, shallowRef, watch } from "vue";
import { useDocumentVisibility, useOnline, useTimeoutFn } from "@vueuse/core";
import type { RequestError } from "@/shared/api/request";
import { getContentRevisionWorkspace, saveContentRevision } from "../api/content-revision.api";
import type { ContentRevisionSavePayload, ContentRevisionWorkspace } from "../api/content-revision.api";
import { creativeClone, useCreativeWorkspaceStore } from "./creative-workspace.store";
import { creativeDocumentKey } from "../lib/creative-document";
import type { FlowStepResult } from "./creative-flow";

/** 仅当前外层动作持有的保存作用域；Runtime通过对象身份核对，不是HTTP强制保存参数。 */
export interface CreativeDocumentFlowScope {
  readonly workspaceId: string;
  readonly contentItemId: string;
  readonly current: () => boolean;
}

/** 停止输入后保存；连续编辑时最多等待 15 秒，IME/弹窗/离线时暂停。 */
const SAVE_DELAY_MS = 1500;
const SAVE_MAX_WAIT_MS = 15000;
/** 与内容 Owner 错误码对应，不将其他失败误判为已拒绝或已成功。 */
const REVISION_CONFLICT_CODES = new Set([15060, 15061]);
/** 内容 Owner 在写入前明确拒绝的格式/证据错误；此前结果未知的请求仍不能因此消除。 */
const REVISION_REJECTED_CODES = new Set([15053, 15059, 15065]);

/** 对比被用户查看的服务器编辑位置，不因只有作品 ID 相同就采用新的工作行。 */
export function sameCreativeHead(left: ContentRevisionWorkspace, right: ContentRevisionWorkspace): boolean {
  return (
    left.workspaceId === right.workspaceId &&
    left.contentItemId === right.contentItemId &&
    left.version === right.version &&
    left.frozenBodyId === right.frozenBodyId &&
    left.working?.contentBodyId === right.working?.contentBodyId &&
    left.working?.bodyVersion === right.working?.bodyVersion &&
    left.working?.bodyHash === right.working?.bodyHash
  );
}

/** 一个工作稿只有一个在途保存；未知结果保留原载荷，不换新 CAS 自动覆盖。 */
export function useCreativeDocumentPersistence(options: {
  workspaceId: () => string;
  enabled: () => boolean;
  interactive: () => boolean;
  flowEnabled?: (scope: CreativeDocumentFlowScope) => boolean;
}) {
  const store = useCreativeWorkspaceStore();
  const saving = ref(false);
  const checking = ref(false);
  const error = ref("");
  const attempt = shallowRef<ContentRevisionSavePayload | null>(null);
  const rejectedDocument = ref("");
  let uncertain = false;
  const online = useOnline();
  const visibility = useDocumentVisibility();
  const busy = computed(() => saving.value || checking.value);
  const pending = computed(() => Boolean(attempt.value));
  let generation = 0;
  let disposed = false;
  let controller: AbortController | null = null;
  const debounce = useTimeoutFn(() => void save(), SAVE_DELAY_MS, { immediate: false });
  const deadline = useTimeoutFn(() => void save(), SAVE_MAX_WAIT_MS, { immediate: false });

  function usable() {
    return (
      !disposed &&
      options.enabled() &&
      Boolean(store.head?.working) &&
      store.head?.workspaceId === options.workspaceId()
    );
  }
  const canSave = computed(
    () =>
      usable() &&
      !busy.value &&
      !store.conflict &&
      !options.interactive() &&
      online.value &&
      (pending.value || store.documentDirty)
  );
  function automatic() {
    return (
      canSave.value &&
      visibility.value === "visible" &&
      !pending.value &&
      rejectedDocument.value !== creativeDocumentKey(store.document)
    );
  }
  function stopTimers() {
    debounce.stop();
    deadline.stop();
  }
  function schedule() {
    if (!automatic()) {
      stopTimers();
      return;
    }
    debounce.start();
    if (!deadline.isPending.value) deadline.start();
  }
  function current(ticket: number) {
    return !disposed && ticket === generation && store.head?.workspaceId === options.workspaceId();
  }
  function sameOrNext(expected: string, actual: string) {
    return actual === expected || (/^\d+$/.test(expected) && actual === String(BigInt(expected) + 1n));
  }
  function acknowledges(value: ContentRevisionWorkspace, payload: ContentRevisionSavePayload) {
    const body = value.working;
    return (
      value.workspaceId === payload.workspaceId &&
      value.contentItemId === payload.contentItemId &&
      body?.contentBodyId === payload.contentBodyId &&
      body.status === "working" &&
      sameOrNext(payload.expectedVersion, value.version) &&
      sameOrNext(payload.expectedBodyVersion, body.bodyVersion) &&
      (value.version === payload.expectedVersion) === (body.bodyVersion === payload.expectedBodyVersion) &&
      creativeDocumentKey(body.document) === creativeDocumentKey(payload.document)
    );
  }
  function accept(value: ContentRevisionWorkspace, payload: ContentRevisionSavePayload) {
    if (!acknowledges(value, payload)) return false;
    store.acceptSavedDocument(value, payload.document);
    attempt.value = null;
    uncertain = false;
    rejectedDocument.value = "";
    error.value = "";
    return true;
  }
  /** 普通刷新也不覆盖本地输入；未知保存仅在原提交内容已持久化时推进基线。 */
  function observe(value: ContentRevisionWorkspace) {
    if (!store.head || value.workspaceId !== store.head.workspaceId || value.contentItemId !== store.head.contentItemId)
      return;
    if (attempt.value) {
      if (accept(value, attempt.value)) return;
      if (store.head && !sameCreativeHead(store.head, value)) {
        store.conflict = true;
      }
      return;
    }
    store.acceptHead(value, store.documentDirty || store.conflict);
  }
  /** 原写结果未知且头未变化时不能遗忘请求；头已推进后原双 CAS 不再允许覆盖。 */
  function canUseRemote(value: ContentRevisionWorkspace) {
    if (!store.head || store.head.workspaceId !== value.workspaceId || store.head.contentItemId !== value.contentItemId)
      return false;
    return !attempt.value || !sameCreativeHead(store.head, value);
  }

  async function saveCore() {
    stopTimers();
    const head = store.head!;
    const payload = attempt.value ?? {
      workspaceId: head.workspaceId,
      contentItemId: head.contentItemId,
      contentBodyId: head.working!.contentBodyId,
      expectedVersion: head.version,
      expectedBodyVersion: head.working!.bodyVersion,
      document: creativeClone(store.document),
    };
    attempt.value = payload;
    saving.value = true;
    error.value = "";
    const ticket = generation;
    try {
      const value = await saveContentRevision(payload);
      if (!current(ticket) || !store.head || !sameCreativeHead(store.head, head)) return;
      if (!accept(value, payload)) {
        uncertain = true;
        error.value = "保存响应与原提交不一致，请核对服务器版本，本地稿已保留。";
      }
    } catch (reason) {
      if (!current(ticket)) return;
      const code = Number((reason as RequestError)?.code);
      if (REVISION_CONFLICT_CODES.has(code)) {
        store.conflict = true;
        error.value = "服务器工作稿已变化，本地稿已保留。请查看差异或另存本地稿。";
      } else if (!uncertain && REVISION_REJECTED_CODES.has(code)) {
        rejectedDocument.value = creativeDocumentKey(payload.document);
        attempt.value = null;
        error.value = "正文格式或图片证据未通过校验，本次未保存。请检查正文及图片后重新保存。";
      } else {
        uncertain = true;
        error.value = "本次保存尚未确认。可以继续编辑，再核对保存结果或重试原保存。";
      }
    } finally {
      if (current(ticket)) saving.value = false;
    }
  }

  /** 手动保存/自动保存复用同一原载荷、双CAS及响应核对。 */
  async function save() {
    if (!canSave.value) return;
    await saveCore();
  }

  /** 同一Flow仅豁免自己的外层busy，未知保存、冲突及其他锁始终停止。 */
  async function ensureSavedForFlow(scope: CreativeDocumentFlowScope): Promise<FlowStepResult<ContentRevisionWorkspace>> {
    function validScope() {
      return !disposed && scope.current() && options.flowEnabled?.(scope) === true
        && scope.workspaceId === options.workspaceId() && store.head?.workspaceId === scope.workspaceId
        && store.head.contentItemId === scope.contentItemId;
    }
    if (!validScope()) return { kind: "blocked", reason: "当前保存作用域已失效" };
    if (pending.value) return { kind: "waiting", reason: "recovery" };
    if (busy.value || options.interactive() || !online.value)
      return { kind: "blocked", reason: "请结束当前操作或恢复网络后再保存" };
    if (store.conflict) return { kind: "blocked", reason: "请先处理工作稿版本冲突" };
    if (!store.head?.working) return { kind: "blocked", reason: "尚无可保存工作稿" };
    if (!store.documentDirty) return { kind: "done", value: store.head };
    await saveCore();
    if (!validScope()) return { kind: "blocked", reason: "保存期间创作上下文已变化" };
    if (pending.value) return { kind: "waiting", reason: "recovery" };
    if (store.conflict || store.documentDirty || !store.head?.working)
      return { kind: "blocked", reason: error.value || "保存尚未完成，不能继续冻结或报价" };
    return { kind: "done", value: store.head };
  }

  /** 只读查询当前头；未看到原提交不能证明原写请求已失败，不发起隐式写重试。 */
  async function inspect(): Promise<ContentRevisionWorkspace | null> {
    if (disposed || busy.value || !options.enabled() || !store.head) return null;
    stopTimers();
    const scope = store.head.workspaceId;
    const itemId = store.head.contentItemId;
    const ticket = generation;
    const read = new AbortController();
    controller?.abort();
    controller = read;
    checking.value = true;
    try {
      const value = await getContentRevisionWorkspace({ workspaceId: scope, contentItemId: itemId }, read.signal);
      if (!current(ticket) || read.signal.aborted) return null;
      observe(value);
      if (attempt.value && !store.conflict) {
        error.value = "当前尚未看到原保存结果；这不代表原请求已失败，请重试原保存或稍后再次核对。";
      }
      return value;
    } catch {
      if (current(ticket) && !read.signal.aborted) error.value = "服务器版本暂时无法读取，本地稿保持不变。";
      return null;
    } finally {
      if (current(ticket)) checking.value = false;
    }
  }
  function reset() {
    generation++;
    stopTimers();
    controller?.abort();
    controller = null;
    saving.value = false;
    checking.value = false;
    attempt.value = null;
    uncertain = false;
    rejectedDocument.value = "";
    error.value = "";
  }

  const status = computed(() => {
    if (!store.head) return "尚未建立工作稿";
    if (checking.value) return "正在核对保存";
    if (saving.value) return "正在保存";
    if (store.conflict) return "有版本冲突";
    if (pending.value) return "保存结果待确认";
    if (rejectedDocument.value && store.documentDirty) return "正文未通过保存校验";
    if (!store.head.working) return "已保存定稿";
    if (store.documentDirty) return !online.value ? "离线，修改尚未保存" : "有未保存正文";
    return "正文已保存";
  });
  watch(
    [
      () => store.document,
      () => store.documentDirty,
      () => store.head?.working?.contentBodyId,
      () => store.conflict,
      options.enabled,
      options.interactive,
      online,
      visibility,
      busy,
      pending,
      rejectedDocument,
    ],
    schedule,
    { flush: "post" }
  );
  onScopeDispose(() => {
    disposed = true;
    reset();
  });
  return { saving, checking, busy, pending, canSave, status, error, save, ensureSavedForFlow, inspect, observe, canUseRemote, reset };
}
