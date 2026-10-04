import { onBeforeUnmount, ref, watch, type Ref } from "vue";
import { normalizePlatformKey } from "@/entities/platform";
import { pagePlatformAccounts, pageWorkspacePlatforms } from "@/features/account";
import type { PlatformAccountSummary, WorkspacePlatformSummary } from "@/features/account";
import { listCreativeRecords } from "../api/creative-record.api";
import type { CreativeRecord } from "../api/creative-record.api";
import { creationLaunchPath, type CreationLaunchPreset } from "./creation-launch";

const PAGE_SIZE = 20;

/** 启动器只读目录；切换空间或关闭时取消在途响应，绝不切换全局账号。 */
export function useCreationLauncherRuntime(options: {
  open: Ref<boolean>;
  workspaceId: Ref<string>;
  authenticated: Ref<boolean>;
}) {
  const platforms = ref<WorkspacePlatformSummary[]>([]);
  const platformPage = ref(1);
  const platformTotal = ref(0);
  const platformKey = ref("");
  const selectedPlatform = ref<WorkspacePlatformSummary | null>(null);
  const accounts = ref<PlatformAccountSummary[]>([]);
  const accountPage = ref(1);
  const accountTotal = ref(0);
  const accountQuery = ref("");
  const recent = ref<CreativeRecord[]>([]);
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
  const pathFor = (preset: CreationLaunchPreset) => creationLaunchPath(options.workspaceId.value, preset);
  const pathForRecord = (record: CreativeRecord) => {
    const query = new URLSearchParams({ workspaceId: options.workspaceId.value, briefId: record.briefId });
    if (record.contentItemId) query.set("itemId", record.contentItemId);
    return `/creation?${query}`;
  };

  async function loadPlatforms(page = 1) {
    if (!active()) return;
    platformController.abort();
    platformController = new AbortController();
    const signal = platformController.signal;
    const original = epoch;
    const request = ++platformRequest;
    platformsLoading.value = true;
    platformsError.value = "";
    try {
      const result = await pageWorkspacePlatforms(
        { workspaceId: options.workspaceId.value, page, size: PAGE_SIZE, onlyMine: true }, signal
      );
      if (original !== epoch || request !== platformRequest || signal.aborted) return;
      platforms.value = result.records;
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
    if (!active()) return;
    if (!platformKey.value) {
      accounts.value = [];
      accountPage.value = 1;
      accountTotal.value = 0;
      accountsError.value = "";
      return;
    }
    accountController.abort();
    accountController = new AbortController();
    const signal = accountController.signal;
    const original = epoch;
    const request = ++accountRequest;
    accountsLoading.value = true;
    accountsError.value = "";
    try {
      const result = await pagePlatformAccounts({
        workspaceId: options.workspaceId.value,
        ...(platformKey.value ? { platformKey: platformKey.value } : {}),
        ...(accountQuery.value ? { query: accountQuery.value } : {}),
        page,
        size: PAGE_SIZE,
      }, signal);
      if (original !== epoch || request !== accountRequest || signal.aborted) return;
      accounts.value = result.records;
      accountTotal.value = result.totalCount;
      accountPage.value = page;
    } catch (error) {
      if (original === epoch && request === accountRequest && !signal.aborted)
        accountsError.value = error instanceof Error ? error.message : "账号目录读取失败";
    } finally {
      if (original === epoch && request === accountRequest) accountsLoading.value = false;
    }
  }

  function choosePlatform(value: unknown) {
    platformKey.value = typeof value === "string" ? value : "";
    selectedPlatform.value = platforms.value.find(
      (item) => item.platformKey === platformKey.value
        || normalizePlatformKey(item.platformKey) === normalizePlatformKey(platformKey.value),
    ) ?? null;
    accountPage.value = 1;
    accountTotal.value = 0;
    accounts.value = [];
    accountQuery.value = "";
    accountsError.value = "";
    if (platformKey.value) void loadAccounts();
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
      const workspaceId = options.workspaceId.value;
      const [work, brief] = await Promise.all([
        listCreativeRecords({ workspaceId, kind: "work", limit: 6 }, signal),
        listCreativeRecords({ workspaceId, kind: "brief", limit: 6 }, signal),
      ]);
      if (original !== epoch || request !== recentRequest || signal.aborted) return;
      const workBriefIds = new Set(work.records.map((record) => record.briefId));
      recent.value = [...work.records, ...brief.records.filter((record) => !workBriefIds.has(record.briefId))]
        .sort((a, b) => b.updatedAt.localeCompare(a.updatedAt)).slice(0, 8);
    } catch (error) {
      if (original === epoch && request === recentRequest && !signal.aborted)
        recentError.value = error instanceof Error ? error.message : "最近创作读取失败";
    } finally {
      if (original === epoch && request === recentRequest) recentLoading.value = false;
    }
  }

  watch(
    () => [options.open.value, options.workspaceId.value, options.authenticated.value] as const,
    () => {
      epoch++;
      accountController.abort();
      platformController.abort();
      recentController.abort();
      platforms.value = [];
      accounts.value = [];
      recent.value = [];
      platformPage.value = 1;
      accountPage.value = 1;
      platformTotal.value = 0;
      accountTotal.value = 0;
      platformKey.value = "";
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
        void loadRecent();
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
    platforms, platformPage, platformTotal, platformKey, selectedPlatform, platformsLoading, platformsError,
    accounts, accountPage, accountTotal, accountQuery, accountsLoading, accountsError,
    recent, recentLoading, recentError,
    pageSize: PAGE_SIZE, pathFor, pathForRecord, loadPlatforms, loadAccounts, loadRecent, choosePlatform,
  };
}
