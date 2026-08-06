import type { InspirationIdea } from "@/entities/inspiration";
import {
  generateHotspotExpansion as submitHotspotExpansion,
  getHotspotExpansionSession,
  normalizeHotspotExpansion,
  normalizeHotspotExpansionCreatePayload,
  selectHotspotExpansion as chooseHotspotExpansion,
} from "../../api";
import type { HotspotExpansion } from "../../api";
import type { IdeasState } from "../types";

const POLL_INTERVAL_MS = 1600;
const POLL_MAX_ATTEMPTS = 30;
const TERMINAL_STATUSES = new Set([
  "completed",
  "failed",
  "canceled",
  "cancelled",
  "error",
  "rate_limited",
]);
const RUNNING_STATUSES = new Set(["", "queued", "pending", "running", "generating", "processing"]);
const WORKSPACE_BUSY_REASON = "workspace_generation_concurrency";
const BUSY_QUOTA_STATUS = "busy";

type HotspotId = string | number;

interface HotspotIdentity {
  channelKey: string;
  hotspotKey: string;
  itemId: HotspotId | undefined;
  url: string;
}

interface NotifyLike {
  error: (message: string) => void;
  info: (message: string) => void;
}

interface HotspotExpansionRuntimeOptions {
  cleanId: (value: unknown) => HotspotId | undefined;
  errorMessage: (error: unknown, fallback: string) => string;
  hasIdentity: (identity: HotspotIdentity) => boolean;
  identify: (item: InspirationIdea | undefined) => HotspotIdentity;
  identityPayload: (identity: HotspotIdentity) => {
    channelKey?: string | undefined;
    hotspotKey?: string | undefined;
    itemId?: HotspotId | undefined;
    url?: string | undefined;
  };
  idsMatch: (left: unknown, right: unknown) => boolean;
  notify: NotifyLike;
  state: IdeasState;
}

export interface HotspotExpansionGenerateAction {
  angleCount?: number | undefined;
  contentForm?: string | undefined;
  force?: boolean | undefined;
  item: InspirationIdea;
  targetAccountId?: HotspotId | undefined;
  targetPlatformKey?: string | undefined;
}

export interface HotspotExpansionSelectAction {
  sessionId: string;
  sessionItemId: HotspotId;
}

function normalizedStatus(status: unknown): string {
  return String(status || "").trim().toLowerCase();
}

function isTerminalStatus(status: unknown): boolean {
  return TERMINAL_STATUSES.has(normalizedStatus(status));
}

function shouldPollStatus(status: unknown): boolean {
  const normalized = normalizedStatus(status);
  return RUNNING_STATUSES.has(normalized) || !isTerminalStatus(normalized);
}

function rateLimitMessage(expansion: HotspotExpansion | null | undefined): string {
  const cooldownSeconds = Number(expansion?.cooldownSeconds || 0);
  const quotaStatus = String(expansion?.quotaStatus || "").trim();
  const rateLimitReason = String(expansion?.context?.["rateLimitReason"] || "").trim();
  if (quotaStatus === BUSY_QUOTA_STATUS || rateLimitReason === WORKSPACE_BUSY_REASON) {
    return cooldownSeconds
      ? `当前工作区热点拓展生成任务较多，请 ${cooldownSeconds} 秒后重试`
      : "当前工作区热点拓展生成任务较多，请稍后重试";
  }
  return cooldownSeconds ? `热点拓展过于频繁，请 ${cooldownSeconds} 秒后重试` : "热点拓展过于频繁，请稍后重试";
}

export function useHotspotExpansionRuntime({
  cleanId,
  errorMessage,
  hasIdentity,
  identify,
  identityPayload,
  idsMatch,
  notify,
  state,
}: HotspotExpansionRuntimeOptions) {
  let pollTimer = 0;

  function clearPoll() {
    if (!pollTimer) return;
    window.clearTimeout(pollTimer);
    pollTimer = 0;
  }

  async function openHotspotExpansion(item: InspirationIdea) {
    if (!hasIdentity(identify(item))) {
      notify.info("这个热点暂时不能拓展");
      return;
    }
    clearPoll();
    state.hotspotExpansionError = "";
    state.hotspotExpansionLoading = false;
    state.hotspotExpansions = [];
  }

  function expansionIdentity(expansion: HotspotExpansion) {
    const sessionId = String(expansion.sessionId || "").trim();
    return sessionId ? `session:${sessionId}` : "";
  }

  function upsertExpansion(expansion: HotspotExpansion) {
    const identity = expansionIdentity(expansion);
    state.hotspotExpansions = [
      expansion,
      ...state.hotspotExpansions.filter((item) => expansionIdentity(item) !== identity),
    ];
  }

  async function refreshSession(sessionId: string) {
    const expansion = normalizeHotspotExpansion(await getHotspotExpansionSession({ sessionId }));
    upsertExpansion(expansion);
    return expansion;
  }

  function finishPoll(expansion: HotspotExpansion | null) {
    const status = normalizedStatus(expansion?.generationStatus);
    if (status === "completed") {
      if (expansion?.items?.length) notify.info("热点拓展已生成");
      return;
    }
    if (status === "failed" || status === "error") {
      state.hotspotExpansionError = expansion?.errorMessage || "热点拓展生成失败，可以重试";
      return;
    }
    if (status === "rate_limited") {
      state.hotspotExpansionError = rateLimitMessage(expansion);
      return;
    }
    if (status === "canceled" || status === "cancelled") {
      state.hotspotExpansionError = expansion?.errorMessage || "热点拓展任务已取消，可以重新生成";
    }
  }

  function schedulePoll(sessionId: string, attempt = 0) {
    clearPoll();
    if (attempt >= POLL_MAX_ATTEMPTS) {
      state.hotspotExpansionError = "热点拓展生成耗时较长，可稍后刷新历史结果";
      return;
    }
    pollTimer = window.setTimeout(async () => {
      pollTimer = 0;
      try {
        const expansion = await refreshSession(sessionId);
        if (isTerminalStatus(expansion?.generationStatus)) {
          finishPoll(expansion);
          return;
        }
        schedulePoll(sessionId, attempt + 1);
      } catch (error) {
        if (attempt + 1 >= POLL_MAX_ATTEMPTS) {
          state.hotspotExpansionError = errorMessage(error, "热点拓展结果刷新失败，可稍后手动刷新");
          return;
        }
        schedulePoll(sessionId, attempt + 1);
      }
    }, POLL_INTERVAL_MS);
  }

  async function generateHotspotExpansion(action: HotspotExpansionGenerateAction) {
    const identity = identify(action.item);
    if (!hasIdentity(identity)) {
      notify.info("这个热点暂时不能拓展");
      return null;
    }
    state.hotspotExpansionGenerating = true;
    state.hotspotExpansionError = "";
    try {
      const expansion = normalizeHotspotExpansion(
        await submitHotspotExpansion({
          angleCount: Math.min(Math.max(Number(action.angleCount || 6), 6), 12),
          contentForm: action.contentForm,
          force: Boolean(action.force),
          ...identityPayload(identity),
          targetAccountId: action.targetAccountId,
          targetPlatformKey: action.targetPlatformKey,
        })
      );
      upsertExpansion(expansion);
      if (expansion.rateLimited) {
        finishPoll(expansion);
        return expansion;
      }
      const sessionId = String(expansion.sessionId || "").trim();
      if (sessionId && shouldPollStatus(expansion.generationStatus)) schedulePoll(sessionId);
      if (RUNNING_STATUSES.has(normalizedStatus(expansion.generationStatus))) {
        notify.info("热点拓展任务已提交，完成后会显示在当前弹层");
      }
      return expansion;
    } catch (error) {
      state.hotspotExpansionError = errorMessage(error, "热点拓展生成失败");
      notify.error(state.hotspotExpansionError);
      return null;
    } finally {
      state.hotspotExpansionGenerating = false;
    }
  }

  async function selectHotspotExpansionItem(action: HotspotExpansionSelectAction) {
    state.hotspotExpansionSelecting = true;
    state.hotspotExpansionError = "";
    try {
      const sessionId = String(action.sessionId || "").trim();
      if (!sessionId || cleanId(action.sessionItemId) === undefined) {
        throw new Error("请选择已生成的热点拓展选题");
      }
      const payload = normalizeHotspotExpansionCreatePayload(
        await chooseHotspotExpansion({
          sessionId,
          sessionItemId: action.sessionItemId,
        })
      );
      state.hotspotExpansions = state.hotspotExpansions.map((expansion) => ({
        ...expansion,
        items: expansion.items.map((item) => ({
          ...item,
          selected: sessionId
            ? String(expansion.sessionId || "").trim() === sessionId
              && idsMatch(item.sessionItemId || item.id, action.sessionItemId)
              ? true
              : item.selected
            : item.selected,
        })),
      }));
      notify.info("选题已保存到热点灵感");
      return payload;
    } catch (error) {
      state.hotspotExpansionError = errorMessage(error, "保存选题失败");
      notify.error(state.hotspotExpansionError);
      return null;
    } finally {
      state.hotspotExpansionSelecting = false;
    }
  }

  return {
    dispose: clearPoll,
    generateHotspotExpansion,
    openHotspotExpansion,
    selectHotspotExpansionItem,
  };
}
