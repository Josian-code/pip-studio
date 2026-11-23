import { computed, onUnmounted, ref, watch, type Ref } from "vue";
import { useRoute, useRouter } from "vue-router";
import { getAccountProfileSnapshot, getPlatformAccountIdentity } from "@/features/account";
import type { CreationContentType, CreationMode, CreativeBriefPreviewPayload } from "@/features/content/creation";
import {
  prepareSubscriptionExpansion,
  recoverSubscriptionExpansion,
  startSubscriptionExpansion,
  type SubscriptionExpansionPreparePayload,
  type SubscriptionExpansionSnapshot,
} from "../../api/subscription-expansion.api";
import {
  prepareHotspotManagedExpansion,
  recoverHotspotManagedExpansion,
  startHotspotManagedExpansion,
  type HotspotManagedExpansionPreparePayload,
} from "../../api/hotspot-managed-expansion.api";

/** 原任务只读轮询间隔，单位毫秒，不重复模型请求。 */
const POLL_INTERVAL_MS = 2000;
/** 路由只保存请求身份和来源定位，不保存原文、画像或 Prompt。 */
const REQUEST_QUERY = "subscriptionExpansionRequestId";
/** 请求所属来源，用于刷新恢复弹层，不是来源权限。 */
const ITEM_QUERY = "subscriptionExpansionItemId";
/** 仅当前标签页保留尚未被服务端确认的原准备参数，以原 UUID 重试。 */
const PENDING_PREPARE_PREFIX = "pip-studio:inspiration:pending-expansion";
/** 永久请求 UUID 格式。 */
const UUID_PATTERN = /^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/;
/** 只允许在明确终态后显式发起新一轮。 */
const TERMINAL_STATES = new Set(["completed", "failed", "canceled", "expired"]);
/** 面向用户的任务状态，不把模型完成误称为作品完成。 */
const STATUS_LABELS: Record<string, string> = {
  prepared: "等待确认额度", queued: "等待生成", running: "正在生成方向",
  completed: "方向已生成", failed: "生成未完成", canceled: "任务已取消", expired: "临时方向已过期",
};

interface ExpansionContext {
  sourceKind?: "subscription" | "hotspot";
  workspaceId: Ref<string>;
  identity: Ref<string>;
  authenticated: Ref<boolean>;
  writable: Ref<boolean>;
  sourceId: Ref<string>;
  creationMode: Ref<CreationMode>;
  accountId: Ref<string>;
  contentType: Ref<CreationContentType>;
  userRequirements: Ref<string>;
  /** 创作页明确看到的账号版本与本次条件；独立灵感页沿用原账号读取。 */
  creationContext?: Ref<CreativeBriefPreviewPayload | null>;
  /** 创作 Owner 先保存当前 Brief 并定位地址；失败时不创建发散请求。 */
  beforePrepare?: (() => Promise<boolean>) | undefined;
  onRestoreSource: (itemId: string, title: string) => void;
}

type PreparePayload = SubscriptionExpansionPreparePayload | HotspotManagedExpansionPreparePayload;

function creationContextSignature(value: SubscriptionExpansionSnapshot["creationContext"]) {
  if (!value) return "";
  const input = { ...value.input };
  delete input.sources;
  delete input.factDecisions;
  delete input.replicaMethod;
  // 服务端补齐的 null 与省略均为继承；显式清空的字符串/数组仍参与比较。
  return JSON.stringify({ input, expectedIdentityVersion: value.expectedIdentityVersion,
    expectedProfileVersion: value.expectedProfileVersion }, (_key, field: unknown) => {
    if (field === null) return undefined;
    if (field && typeof field === "object" && !Array.isArray(field))
      return Object.fromEntries(Object.entries(field).sort(([left], [right]) => left.localeCompare(right)));
    return field;
  });
}

function pendingKey(source: "subscription" | "hotspot", workspaceId: string, identity: string) {
  return `${PENDING_PREPARE_PREFIX}:${source}:${workspaceId}:${identity}`;
}

function savePendingPrepare(source: "subscription" | "hotspot", workspaceId: string, identity: string,
  payload: PreparePayload) {
  try {
    sessionStorage.setItem(pendingKey(source, workspaceId, identity), JSON.stringify(payload));
  } catch {
    throw new Error("浏览器无法保留原准备请求，请检查当前标签页存储设置");
  }
}

function readPendingPrepare(source: "subscription" | "hotspot", workspaceId: string, identity: string,
  requestId: string, itemId: string): PreparePayload | null {
  try {
    const raw = sessionStorage.getItem(pendingKey(source, workspaceId, identity));
    if (!raw) return null;
    const value: unknown = JSON.parse(raw);
    if (!value || typeof value !== "object") return null;
    const payload = value as PreparePayload;
    if (payload.workspaceId !== workspaceId || payload.requestId !== requestId ||
        (source === "hotspot" ? (payload as HotspotManagedExpansionPreparePayload).hotspotItemId
          : (payload as SubscriptionExpansionPreparePayload).channelItemId) !== itemId) return null;
    return payload;
  } catch {
    return null;
  }
}

function clearPendingPrepare(source: "subscription" | "hotspot", workspaceId: string, identity: string,
  requestId: string) {
  try {
    const key = pendingKey(source, workspaceId, identity);
    const raw = sessionStorage.getItem(key);
    if (raw && (JSON.parse(raw) as PreparePayload).requestId === requestId) sessionStorage.removeItem(key);
  } catch {
    // 服务端已确认的 Command 不依赖本地缓存清理。
  }
}

/** 订阅私有发散流程：路由持久请求键、有限候选、确认额度、只读恢复和晚到响应隔离。 */
export function useSubscriptionExpansionRuntime(context: ExpansionContext) {
  const hotspot = context.sourceKind === "hotspot";
  const source = hotspot ? "hotspot" : "subscription";
  const requestQuery = hotspot ? "hotspotManagedExpansionRequestId" : REQUEST_QUERY;
  const itemQuery = hotspot ? "hotspotManagedExpansionItemId" : ITEM_QUERY;
  const workspaceQuery = hotspot ? "hotspotManagedExpansionWorkspaceId" : "subscriptionExpansionWorkspaceId";
  const route = useRoute();
  const router = useRouter();
  const snapshot = ref<SubscriptionExpansionSnapshot | null>(null);
  const busy = ref(false);
  const error = ref("");
  const requestId = ref("");
  const recoveredMissing = ref(false);
  const selectedCandidateId = ref("");
  const contextUnavailable = computed(() => Boolean(snapshot.value && context.creationContext
    && !snapshot.value.creationContext));
  const contextChanged = computed(() => Boolean(snapshot.value
    && ((snapshot.value.userRequirements ?? "").trim() !== context.userRequirements.value.trim()
      || context.creationContext?.value && snapshot.value.creationContext
        && creationContextSignature(snapshot.value.creationContext) !== creationContextSignature(context.creationContext.value))));
  let epoch = 0;
  let controller: AbortController | null = null;
  let timer: ReturnType<typeof setTimeout> | null = null;
  const candidate = computed(() => snapshot.value?.candidates.find(
    (item) => String(item.candidateId) === selectedCandidateId.value,
  ) ?? null);
  const canPrepare = computed(() => !requestId.value || Boolean(snapshot.value &&
    TERMINAL_STATES.has(snapshot.value.status)));
  const statusLabel = computed(() => STATUS_LABELS[snapshot.value?.status ?? ""] ?? "等待恢复原任务");

  function stop() {
    epoch++;
    controller?.abort();
    controller = null;
    if (timer) clearTimeout(timer);
    timer = null;
    busy.value = false;
  }

  function valid(version: number, workspaceId: string, itemId: string) {
    return epoch === version && context.workspaceId.value === workspaceId &&
      context.sourceId.value === itemId && context.authenticated.value && context.writable.value;
  }

  function accept(value: SubscriptionExpansionSnapshot | null, itemId: string) {
    if (value && (hotspot ? value.hotspotItemId : value.channelItemId) !== itemId)
      throw new Error("原发散请求与当前来源不一致");
    snapshot.value = value;
    recoveredMissing.value = value === null;
    if (!value) error.value = "暂未找到原请求结果，请核对或重试原准备，不会自动开启新任务。";
    else clearPendingPrepare(source, context.workspaceId.value, context.identity.value, requestId.value);
  }

  function scheduleRecovery() {
    if (timer) clearTimeout(timer);
    if (["queued", "running"].includes(snapshot.value?.status ?? "")) {
      timer = setTimeout(() => { void recover(); }, POLL_INTERVAL_MS);
    }
  }

  async function recover() {
    if (busy.value || !UUID_PATTERN.test(requestId.value) || !context.authenticated.value ||
        !context.writable.value || !context.workspaceId.value || !context.sourceId.value) return;
    const version = epoch;
    const workspaceId = context.workspaceId.value;
    const itemId = context.sourceId.value;
    busy.value = true;
    error.value = "";
    controller = new AbortController();
    try {
      const value = hotspot
        ? await recoverHotspotManagedExpansion({ workspaceId, requestId: requestId.value }, controller.signal)
        : await recoverSubscriptionExpansion({ workspaceId, requestId: requestId.value }, controller.signal);
      if (!valid(version, workspaceId, itemId)) return;
      accept(value, itemId);
      if (value?.sourceTitle) context.onRestoreSource(itemId, value.sourceTitle);
    } catch (failure) {
      if (valid(version, workspaceId, itemId)) {
        error.value = failure instanceof Error ? failure.message : "原任务暂不可读取，请稍后恢复";
      }
    } finally {
      if (valid(version, workspaceId, itemId)) {
        busy.value = false;
        scheduleRecovery();
      }
    }
  }

  async function prepare() {
    if (busy.value) return;
    if (!canPrepare.value) {
      await recover();
      return;
    }
    if (!context.authenticated.value || !context.writable.value || !context.workspaceId.value ||
        !context.sourceId.value) {
      error.value = "当前工作空间没有创作权限";
      return;
    }
    const mode = context.creationMode.value;
    const accountId = mode === "social" ? context.accountId.value : "";
    if (mode === "social" && !accountId) {
      error.value = "请先选择账号，再生成符合账号画像的方向";
      return;
    }
    if (context.beforePrepare) {
      const version = epoch;
      const workspaceId = context.workspaceId.value;
      const itemId = context.sourceId.value;
      busy.value = true;
      error.value = "";
      try {
        if (!await context.beforePrepare() || !valid(version, workspaceId, itemId)) return;
      } catch (failure) {
        if (valid(version, workspaceId, itemId))
          error.value = failure instanceof Error ? failure.message : "创作条件尚未保存，请重试后生成方向";
        return;
      } finally {
        if (valid(version, workspaceId, itemId)) busy.value = false;
      }
    }
    stop();
    const version = epoch;
    const workspaceId = context.workspaceId.value;
    const itemId = context.sourceId.value;
    const form = context.contentType.value;
    const requirements = context.userRequirements.value.trim();
    const creationContext = context.creationContext?.value;
    const contextSignature = creationContextSignature(creationContext);
    if (context.creationContext && !creationContext) {
      error.value = "请先读取当前账号画像，再生成方向";
      return;
    }
    if (requirements.length > 2000) {
      error.value = "本次方向要求不能超过2000字";
      return;
    }
    busy.value = true;
    error.value = "";
    controller = new AbortController();
    try {
      const payload: SubscriptionExpansionPreparePayload | HotspotManagedExpansionPreparePayload = hotspot
        ? { workspaceId, requestId: crypto.randomUUID(), hotspotItemId: itemId,
          creationMode: mode, contentType: form, userRequirements: requirements }
        : { workspaceId, requestId: crypto.randomUUID(), channelItemId: itemId,
          creationMode: mode, contentType: form, userRequirements: requirements };
      if (creationContext) {
        if (creationContext.workspaceId !== workspaceId || creationContext.input.creationMode !== mode
            || (creationContext.input.accountId ?? "") !== accountId
            || creationContext.input.contentType !== form) throw new Error("创作条件已变化，请核对后再生成方向");
        payload.creationInput = JSON.parse(JSON.stringify(creationContext.input));
        if (accountId) {
          if (creationContext.expectedIdentityVersion == null || creationContext.expectedProfileVersion == null)
            throw new Error("请先重新读取账号画像");
          payload.accountId = accountId;
          payload.expectedIdentityVersion = creationContext.expectedIdentityVersion;
          payload.expectedProfileVersion = creationContext.expectedProfileVersion;
        }
      } else if (accountId) {
        const [account, profile] = await Promise.all([
          getPlatformAccountIdentity({ workspaceId, accountId }),
          getAccountProfileSnapshot({ workspaceId, accountId }),
        ]);
        if (account.identityVersion !== profile.identityVersion) throw new Error("账号画像已变化，请重新选择");
        payload.accountId = accountId;
        payload.expectedIdentityVersion = account.identityVersion;
        payload.expectedProfileVersion = profile.profileVersion;
      }
      if (!valid(version, workspaceId, itemId) || mode !== context.creationMode.value ||
          form !== context.contentType.value || accountId !== (context.creationMode.value === "social"
            ? context.accountId.value : "") || requirements !== context.userRequirements.value.trim()
          || contextSignature !== creationContextSignature(context.creationContext?.value)) return;
      savePendingPrepare(source, workspaceId, context.identity.value, payload);
      await router.replace({ query: {
        ...route.query, [requestQuery]: payload.requestId, [itemQuery]: itemId,
        [workspaceQuery]: workspaceId,
      } });
      if (!valid(version, workspaceId, itemId)) return;
      requestId.value = payload.requestId;
      selectedCandidateId.value = "";
      snapshot.value = null;
      recoveredMissing.value = false;
      const value = hotspot
        ? await prepareHotspotManagedExpansion(payload as HotspotManagedExpansionPreparePayload, controller?.signal)
        : await prepareSubscriptionExpansion(payload as SubscriptionExpansionPreparePayload, controller?.signal);
      if (valid(version, workspaceId, itemId)) accept(value, itemId);
    } catch (failure) {
      if (valid(version, workspaceId, itemId)) {
        error.value = failure instanceof Error ? failure.message : "准备结果不明，请恢复原任务";
      }
    } finally {
      if (valid(version, workspaceId, itemId)) busy.value = false;
    }
  }

  async function retryOriginalPrepare() {
    if (busy.value || !recoveredMissing.value || !UUID_PATTERN.test(requestId.value)) return;
    const workspaceId = context.workspaceId.value;
    const itemId = context.sourceId.value;
    const payload = readPendingPrepare(source, workspaceId, context.identity.value, requestId.value, itemId);
    if (!payload) {
      error.value = "当前标签页没有原准备参数，请先核对原任务；不能用新请求代替未知结果。";
      return;
    }
    const version = epoch;
    busy.value = true;
    error.value = "";
    controller = new AbortController();
    try {
      const value = hotspot
        ? await prepareHotspotManagedExpansion(payload as HotspotManagedExpansionPreparePayload, controller.signal)
        : await prepareSubscriptionExpansion(payload as SubscriptionExpansionPreparePayload, controller.signal);
      if (valid(version, workspaceId, itemId)) accept(value, itemId);
    } catch (failure) {
      if (valid(version, workspaceId, itemId)) {
        error.value = failure instanceof Error ? failure.message : "原准备结果未知，请继续核对原任务";
      }
    } finally {
      if (valid(version, workspaceId, itemId)) busy.value = false;
    }
  }

  async function discardMissingPrepare() {
    if (busy.value || !recoveredMissing.value || !requestId.value) return;
    const version = epoch;
    const workspaceId = context.workspaceId.value;
    const itemId = context.sourceId.value;
    const originalRequestId = requestId.value;
    busy.value = true;
    try {
      const query = { ...route.query };
      delete query[requestQuery];
      delete query[itemQuery];
      delete query[workspaceQuery];
      await router.replace({ query });
      if (!valid(version, workspaceId, itemId)) return;
      clearPendingPrepare(source, workspaceId, context.identity.value, originalRequestId);
      stop();
      requestId.value = "";
      recoveredMissing.value = false;
      error.value = "";
    } catch (failure) {
      if (valid(version, workspaceId, itemId)) {
        error.value = failure instanceof Error ? failure.message : "无法放弃原请求，请继续核对";
      }
    } finally {
      if (valid(version, workspaceId, itemId)) busy.value = false;
    }
  }

  async function start() {
    const original = snapshot.value;
    if (busy.value || original?.status !== "prepared") return;
    const version = epoch;
    const workspaceId = context.workspaceId.value;
    const itemId = context.sourceId.value;
    if (!valid(version, workspaceId, itemId) ||
        (hotspot ? original.hotspotItemId : original.channelItemId) !== itemId) return;
    busy.value = true;
    error.value = "";
    controller = new AbortController();
    try {
      const startPayload = {
        workspaceId, commandId: original.commandId, expectedScopeHash: original.scopeHash,
      };
      const value = hotspot
        ? await startHotspotManagedExpansion(startPayload, controller.signal)
        : await startSubscriptionExpansion(startPayload, controller.signal);
      if (valid(version, workspaceId, itemId)) accept(value, itemId);
    } catch (failure) {
      if (valid(version, workspaceId, itemId)) {
        error.value = failure instanceof Error ? failure.message : "启动结果不明，请恢复原任务";
      }
    } finally {
      if (valid(version, workspaceId, itemId)) {
        busy.value = false;
        scheduleRecovery();
      }
    }
  }

  watch([context.workspaceId, context.identity, context.authenticated, context.writable, context.sourceId], () => {
    stop();
    snapshot.value = null;
    recoveredMissing.value = false;
    requestId.value = "";
    selectedCandidateId.value = "";
    error.value = "";
    const key = String(route.query[requestQuery] ?? "");
    const item = String(route.query[itemQuery] ?? "");
    const workspace = String(route.query[workspaceQuery] ?? "");
    if (UUID_PATTERN.test(key) && workspace === context.workspaceId.value &&
        item && (!context.sourceId.value || item === context.sourceId.value) &&
        context.authenticated.value && context.writable.value) {
      if (!context.sourceId.value) context.onRestoreSource(item, "");
      requestId.value = key;
      void recover();
    }
  }, { immediate: true, flush: "sync" });

  onUnmounted(stop);
  return {
    snapshot, busy, error, requestId, selectedCandidateId, candidate, canPrepare, recoveredMissing, statusLabel, contextChanged, contextUnavailable,
    prepare, retryOriginalPrepare, discardMissingPrepare, start, recover,
  };
}
