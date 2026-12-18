import { computed, onBeforeUnmount, ref, watch, type Ref } from "vue";
import { normalizePlatformKey } from "@/entities/platform";
import { pagePlatformAccounts, pageWorkspacePlatforms } from "@/features/account";
import type { PlatformAccountSummary, WorkspacePlatformSummary } from "@/features/account";
import { appMessage } from "@/shared/lib/notification";
import { buildCommandIdempotencyKey, commandJson, confirmCommandForExecution, createCommand } from "@/features/execution/command";
import type { CommandResponse } from "@/features/execution/command";
import { CREATIVE_RECORD_DELETE_COMMAND, deleteCreativeRecord, listCreativeRecords } from "../api/creative-record.api";
import type { CreativeRecord } from "../api/creative-record.api";
import { creationLaunchPath, type CreationLaunchPreset } from "./creation-launch";

/** 目录按批读取，弹窗滚动追加，不一次拉取全部账号。 */
const PAGE_SIZE = 20;

/** 启动器读取目录并确认删除记录；切换空间或关闭时忽略在途响应。 */
export function useCreationLauncherRuntime(options: {
  open: Ref<boolean>;
  workspaceId: Ref<string>;
  userId: Ref<string>;
  canWrite: Ref<boolean>;
  authenticated: Ref<boolean>;
  includeRecent?: boolean;
}) {
  const platforms = ref<WorkspacePlatformSummary[]>([]);
  const platformPage = ref(1);
  const platformTotal = ref(0);
  const platformKey = ref("");
  const platformQuery = ref("");
  const selectedPlatform = ref<WorkspacePlatformSummary | null>(null);
  const accounts = ref<PlatformAccountSummary[]>([]);
  const accountPage = ref(1);
  const accountTotal = ref(0);
  const accountQuery = ref("");
  const recent = ref<CreativeRecord[]>([]);
  const deleteTargets = ref<CreativeRecord[]>([]);
  const deleteTarget = computed(() => deleteTargets.value[0] ?? null);
  const deleteAll = ref(false);
  const collectingDeletes = ref(false);
  const deleteError = ref("");
  const deleting = ref(false);
  let deleteAttempts = new Map<string, { requestId: string; command: CommandResponse | null }>();
  const accountsLoading = ref(false);
  const platformsLoading = ref(false);
  const recentLoading = ref(false);
  const accountsError = ref("");
  const platformsError = ref("");
  const recentError = ref("");
  let epoch = 0;
  let accountRequest = 0;
  let platformRequest = 0;
  let recentRequest = 0;
  let accountController = new AbortController();
  let platformController = new AbortController();
  let recentController = new AbortController();

  const active = () => options.open.value && options.authenticated.value && Boolean(options.workspaceId.value);
  const hasMorePlatforms = computed(() => platformPage.value * PAGE_SIZE < platformTotal.value);
  const hasMoreAccounts = computed(() => accountPage.value * PAGE_SIZE < accountTotal.value);
  const canDeleteRecent = computed(() => active() && options.canWrite.value && !deleting.value && !collectingDeletes.value);
  const deleteOpen = computed({
    get: () => deleteTargets.value.length > 0,
    set: (open: boolean) => { if (!open && !deleting.value) deleteTargets.value = []; },
  });
  const pathFor = (preset: CreationLaunchPreset) => creationLaunchPath(options.workspaceId.value, preset);
  const pathForRecord = (record: CreativeRecord) => {
    const query = new URLSearchParams({ workspaceId: options.workspaceId.value, briefId: record.briefId });
    if (record.contentItemId) query.set("itemId", record.contentItemId);
    if (record.commandId) query.set("commandId", record.commandId);
    return `/creation?${query}`;
  };

  function askDeleteRecent(record: CreativeRecord) {
    if (!canDeleteRecent.value) return;
    deleteAll.value = false;
    deleteTargets.value = [record];
    deleteError.value = "";
    deleteAttempts = new Map();
  }

  /** 收集此刻同空间的全部生成记录，确认后只删除这份清单，后续新创作不会被加入。 */
  async function askDeleteAllRecent() {
    if (!canDeleteRecent.value) return;
    const original = epoch;
    collectingDeletes.value = true;
    try {
      const records = await readRecentRecords();
      if (original !== epoch) return;
      if (!records.length) { await loadRecent(); return; }
      deleteAll.value = true;
      deleteTargets.value = records;
      deleteError.value = "";
      deleteAttempts = new Map();
    } catch (error) {
      if (original === epoch) appMessage.error(error instanceof Error ? error.message : "读取待删除创作失败");
    } finally {
      if (original === epoch) collectingDeletes.value = false;
    }
  }

  async function confirmDeleteRecent() {
    if (!deleteTargets.value.length || !canDeleteRecent.value) return;
    const records = [...deleteTargets.value];
    const attempts = deleteAttempts;
    const original = epoch;
    const workspaceId = options.workspaceId.value;
    const context = { workspaceId, activePlatformAccountId: null };
    let removed = 0;
    let firstError = "";
    deleting.value = true;
    deleteError.value = "";
    try {
      for (const record of records) {
        if (original !== epoch || !active() || !options.canWrite.value) break;
        const intent = {
          kind: record.contentItemId ? "work" as const : "brief" as const,
          recordId: record.recordId, briefId: record.briefId, expectedUpdatedAt: record.updatedAt,
        };
        let attempt = attempts.get(record.recordId);
        if (!attempt) {
          attempt = { requestId: buildCommandIdempotencyKey("creation-delete"), command: null };
          attempts.set(record.recordId, attempt);
        }
        try {
          if (!attempt.command) {
            const command = await createCommand({
              ...context, commandType: CREATIVE_RECORD_DELETE_COMMAND, commandSource: "web",
              idempotencyKey: attempt.requestId, riskLevel: "high", requiresConfirmation: true,
              requestJson: commandJson(intent),
            });
            if (original !== epoch) return;
            attempt.command = command;
          }
          const command = await confirmCommandForExecution(context, attempt.command, intent);
          if (original !== epoch || !options.canWrite.value) return;
          attempt.command = command;
          await deleteCreativeRecord({ workspaceId, ...intent, commandId: String(command.commandId) });
          if (original !== epoch) return;
          removed++;
          deleteTargets.value = deleteTargets.value.filter((item) => item.recordId !== record.recordId);
          recent.value = recent.value.filter((item) => item.recordId !== record.recordId);
        } catch (error) {
          if (original !== epoch) return;
          if (!firstError) firstError = error instanceof Error ? error.message : "删除创作失败，请重试";
        }
      }
      if (original !== epoch) return;
      if (deleteTargets.value.length) {
        deleteError.value = deleteAll.value
          ? `已删除 ${removed} 条，剩余 ${deleteTargets.value.length} 条未删除。${firstError || "当前操作已停止。"}`
          : firstError || "当前操作已停止。";
        appMessage.error(deleteError.value);
      } else appMessage.success(deleteAll.value ? `已删除 ${removed} 条创作` : "创作已删除");
      await loadRecent();
    } finally {
      if (original === epoch) deleting.value = false;
    }
  }

  async function loadPlatforms(page = 1) {
    if (!active() || page > 1 && platformsLoading.value) return;
    platformController.abort();
    platformController = new AbortController();
    const signal = platformController.signal;
    const original = epoch;
    const request = ++platformRequest;
    platformsLoading.value = true;
    platformsError.value = "";
    if (page === 1) {
      platforms.value = [];
      platformPage.value = 1;
      platformTotal.value = 0;
    }
    try {
      const result = await pageWorkspacePlatforms(
        { workspaceId: options.workspaceId.value, page, size: PAGE_SIZE, onlyMine: false,
          ...(platformQuery.value ? { query: platformQuery.value } : {}) }, signal
      );
      if (original !== epoch || request !== platformRequest || signal.aborted) return;
      platforms.value = page === 1 ? result.records
        : [...new Map([...platforms.value, ...result.records].map((item) => [item.platformKey, item])).values()];
      platformTotal.value = result.totalCount;
      platformPage.value = page;
    } catch (error) {
      if (original === epoch && request === platformRequest && !signal.aborted)
        platformsError.value = error instanceof Error ? error.message : "平台目录读取失败";
    } finally {
      if (original === epoch && request === platformRequest) platformsLoading.value = false;
    }
  }

  async function loadAccounts(page = 1) {
    if (!active() || page > 1 && accountsLoading.value) return;
    accountController.abort();
    accountController = new AbortController();
    const signal = accountController.signal;
    const original = epoch;
    const request = ++accountRequest;
    accountsLoading.value = true;
    accountsError.value = "";
    if (page === 1) {
      accounts.value = [];
      accountTotal.value = 0;
      accountPage.value = 1;
    }
    try {
      const result = await pagePlatformAccounts({
        workspaceId: options.workspaceId.value,
        ...(platformKey.value ? { platformKey: platformKey.value } : {}),
        ...(accountQuery.value ? { query: accountQuery.value } : {}),
        page,
        size: PAGE_SIZE,
      }, signal);
      if (original !== epoch || request !== accountRequest || signal.aborted) return;
      accounts.value = page === 1 ? result.records
        : [...new Map([...accounts.value, ...result.records].map((item) => [item.id, item])).values()];
      accountTotal.value = result.totalCount;
      accountPage.value = page;
    } catch (error) {
      if (original === epoch && request === accountRequest && !signal.aborted)
        accountsError.value = error instanceof Error ? error.message : "账号目录读取失败";
    } finally {
      if (original === epoch && request === accountRequest) accountsLoading.value = false;
    }
  }

  async function loadMorePlatforms() {
    if (hasMorePlatforms.value) await loadPlatforms(platformPage.value + 1);
  }

  async function loadMoreAccounts() {
    if (hasMoreAccounts.value) await loadAccounts(accountPage.value + 1);
  }

  function choosePlatform(value: unknown) {
    accountController.abort();
    accountRequest++;
    accountsLoading.value = false;
    platformKey.value = typeof value === "string" ? value : "";
    selectedPlatform.value = platformKey.value ? platforms.value.find(
      (item) => item.platformKey === platformKey.value
        || normalizePlatformKey(item.platformKey) === normalizePlatformKey(platformKey.value),
    ) ?? null : null;
    accountPage.value = 1;
    accountTotal.value = 0;
    accounts.value = [];
    accountQuery.value = "";
    accountsError.value = "";
    void loadAccounts();
  }

  /** 有界逐页读取生成记录；稀疏页继续推进游标，删除全部时不受首页八条限制。 */
  async function readRecentRecords(maxRecords?: number, signal?: AbortSignal): Promise<CreativeRecord[]> {
    const original = epoch;
    const workspaceId = options.workspaceId.value;
    const records = new Map<string, CreativeRecord>();
    let beforeUpdatedAt: string | undefined;
    let beforeRecordId: string | undefined;
    do {
      const page = await listCreativeRecords({ workspaceId, kind: "work", generatedOnly: true,
        limit: maxRecords ? Math.min(50, maxRecords - records.size) : 50,
        ...(beforeUpdatedAt && beforeRecordId ? { beforeUpdatedAt, beforeRecordId } : {}) }, signal);
      if (original !== epoch || signal?.aborted) return [];
      for (const record of page.records) records.set(record.recordId, record);
      if (!page.hasMore || maxRecords && records.size >= maxRecords) break;
      if (!page.nextUpdatedAt || !page.nextRecordId
          || page.nextUpdatedAt === beforeUpdatedAt && page.nextRecordId === beforeRecordId)
        throw new Error("最近创作读取不完整，请重试");
      beforeUpdatedAt = page.nextUpdatedAt;
      beforeRecordId = page.nextRecordId;
    } while (original === epoch && !signal?.aborted);
    return [...records.values()];
  }

  async function loadRecent() {
    if (!active()) return;
    recentController.abort();
    recentController = new AbortController();
    const signal = recentController.signal;
    const original = epoch;
    const request = ++recentRequest;
    recentLoading.value = true;
    recentError.value = "";
    try {
      const records = await readRecentRecords(8, signal);
      if (original !== epoch || request !== recentRequest || signal.aborted) return;
      recent.value = records;
    } catch (error) {
      if (original === epoch && request === recentRequest && !signal.aborted)
        recentError.value = error instanceof Error ? error.message : "最近创作读取失败";
    } finally {
      if (original === epoch && request === recentRequest) recentLoading.value = false;
    }
  }

  watch(
    () => [options.open.value, options.workspaceId.value, options.userId.value, options.authenticated.value] as const,
    () => {
      epoch++;
      accountController.abort();
      platformController.abort();
      recentController.abort();
      platforms.value = [];
      accounts.value = [];
      recent.value = [];
      deleteTargets.value = [];
      deleteAttempts = new Map();
      deleteAll.value = false;
      collectingDeletes.value = false;
      deleteError.value = "";
      deleting.value = false;
      platformPage.value = 1;
      accountPage.value = 1;
      platformTotal.value = 0;
      accountTotal.value = 0;
      platformKey.value = "";
      platformQuery.value = "";
      selectedPlatform.value = null;
      accountQuery.value = "";
      accountsError.value = "";
      platformsError.value = "";
      recentError.value = "";
      accountsLoading.value = false;
      platformsLoading.value = false;
      recentLoading.value = false;
      if (active()) {
        void loadPlatforms();
        if (options.includeRecent !== false) void loadRecent();
      }
    },
    { immediate: true }
  );
  onBeforeUnmount(() => {
    epoch++;
    accountController.abort();
    platformController.abort();
    recentController.abort();
  });

  return {
    platforms, platformPage, platformTotal, platformKey, platformQuery, selectedPlatform, platformsLoading, platformsError,
    accounts, accountPage, accountTotal, accountQuery, accountsLoading, accountsError,
    hasMorePlatforms, hasMoreAccounts, loadMorePlatforms, loadMoreAccounts,
    recent, recentLoading, recentError, canDeleteRecent, askDeleteRecent, confirmDeleteRecent,
    deleteOpen, deleteTarget, deleteTargets, deleteAll, collectingDeletes, deleteError, deleting, askDeleteAllRecent,
    pageSize: PAGE_SIZE, pathFor, pathForRecord, loadPlatforms, loadAccounts, loadRecent, choosePlatform,
  };
}
