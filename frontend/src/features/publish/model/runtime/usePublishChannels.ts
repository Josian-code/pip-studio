import { computed, onScopeDispose, ref } from "vue";
import type { Ref } from "vue";
import { pagePlatformAccounts, pageWorkspacePlatforms } from "@/features/account";
import type { PlatformAccountSummary, WorkspacePlatformSummary } from "@/features/account";
import type { ContentRevision } from "@/features/content/creation";
import { getPublishCapability } from "../../api/publish-capability.api";
import { channelChoice, platformBlocker } from "../../lib/publishChannels";
import type { ChannelChoice, PublishAccount } from "../../lib/publishChannels";

/** 避免对空间内所有账号逐一请求能力，单页并行数有界。 */
const PAGE_SIZE = 12;
const DIRECTORY_SIZE = 50;
const CHECK_CONCURRENCY = 3;
export const SCENE_PAGE_SIZE = 50;

export function usePublishChannels(revision: Ref<ContentRevision | null>, canWrite: Ref<boolean>) {
  const platforms = ref<WorkspacePlatformSummary[]>([]);
  const directoryError = ref("");
  const directoryLoading = ref(false);
  const platformPage = ref(1);
  const platformTotal = ref(0);
  const platformQuery = ref("");
  const platformFilter = ref("");
  const accounts = ref<PlatformAccountSummary[]>([]);
  const accountPage = ref(1);
  const accountQuery = ref("");
  const accountTotal = ref(0);
  const accountError = ref("");
  const accountLoading = ref(false);
  const checks = ref<Record<string, ChannelChoice>>({});
  let directory = new AbortController();
  let pageRead = new AbortController();
  let platformSearch = "";
  let accountSearch = "";

  const channels = computed(() => platforms.value.map((platform) => {
    const reason = platformBlocker(platform, revision.value?.document.contentType ?? "");
    const rows = accounts.value.filter((item) => item.platformKey === platform.platformKey);
    const exhausted = rows.length > 0 && rows.length === platform.accountCount
      && rows.every((item) => checks.value[item.id]?.blocker && checks.value[item.id]!.total <= SCENE_PAGE_SIZE);
    const blocker = !canWrite.value ? "没有发布权限" : reason
      || (exhausted ? checks.value[rows[0]!.id]!.blocker : "");
    return { ...platform, blocker };
  }).sort((left, right) => Number(Boolean(left.blocker)) - Number(Boolean(right.blocker))));

  function reset() {
    directory.abort();
    pageRead.abort();
    platforms.value = [];
    accounts.value = [];
    platformFilter.value = platformQuery.value = accountQuery.value = "";
    platformSearch = accountSearch = "";
    directoryError.value = accountError.value = "";
    directoryLoading.value = accountLoading.value = false;
    platformTotal.value = accountTotal.value = 0;
    platformPage.value = accountPage.value = 1;
    checks.value = {};
  }
  onScopeDispose(reset);

  async function loadPlatforms(page = 1) {
    const original = revision.value;
    if (!original) return;
    directory.abort();
    directory = new AbortController();
    const { signal } = directory;
    directoryLoading.value = true;
    directoryError.value = "";
    if (page === 1) platformSearch = platformQuery.value.trim();
    try {
      const data = await pageWorkspacePlatforms({ workspaceId: original.workspaceId, page,
        query: platformSearch, onlyMine: false, size: DIRECTORY_SIZE }, signal);
      if (signal.aborted || original !== revision.value) return;
      const rows = page === 1 ? [] : platforms.value;
      platforms.value = [...new Map([...rows, ...data.records].map((item) => [item.platformKey, item])).values()];
      platformPage.value = page;
      platformTotal.value = data.totalCount;
    } catch (reason) {
      if (!signal.aborted) directoryError.value = reason instanceof Error ? reason.message : "平台目录读取失败";
    } finally {
      if (!signal.aborted) directoryLoading.value = false;
    }
  }

  async function loadAccounts(page = 1) {
    const original = revision.value;
    if (!original) return;
    pageRead.abort();
    pageRead = new AbortController();
    const { signal } = pageRead;
    accountLoading.value = true;
    accountError.value = "";
    if (page === 1) accountSearch = accountQuery.value.trim();
    checks.value = {};
    accounts.value = [];
    accountTotal.value = 0;
    try {
      const data = await pagePlatformAccounts({ workspaceId: original.workspaceId, query: accountSearch, page,
        ...(platformFilter.value ? { platformKey: platformFilter.value } : {}), size: PAGE_SIZE }, signal);
      if (signal.aborted || original !== revision.value) return;
      if (data.records.some((row) => row.workspaceId !== original.workspaceId
        || (platformFilter.value && row.platformKey !== platformFilter.value))) throw new Error("账号归属已变化，请重读");
      accounts.value = data.records;
      accountTotal.value = data.totalCount;
      accountPage.value = page;
      const pending = data.records.slice();
      async function next() {
        while (!signal.aborted && pending.length && original) {
          const account = pending.shift()!;
          const platform = platforms.value.find((item) => item.platformKey === account.platformKey);
          const blocker = !canWrite.value ? "没有发布权限" : !account.catalogAvailable ? "平台目录不可用"
            : platform && platformBlocker(platform, original.document.contentType);
          try {
            if (blocker) {
              checks.value[account.id] = { scenes: [], blocker, total: 0, identityVersion: 0 };
              continue;
            }
            const choice = await inspect(account, original, 1, signal);
            if (!signal.aborted && revision.value === original) checks.value[account.id] = choice;
          } catch (error) {
            if (!signal.aborted) checks.value[account.id] = { scenes: [], total: 0, identityVersion: 0,
              blocker: error instanceof Error ? error.message : "能力读取失败，请重试" };
          }
        }
      }
      await Promise.all(Array.from({ length: Math.min(CHECK_CONCURRENCY, pending.length) }, next));
    } catch (reason) {
      if (!signal.aborted) accountError.value = reason instanceof Error ? reason.message : "账号读取失败";
    } finally {
      if (!signal.aborted) accountLoading.value = false;
    }
  }

  async function inspect(account: PublishAccount, original: ContentRevision, page: number, signal?: AbortSignal,
    sceneKey?: string, testGrantId?: string) {
    const data = await getPublishCapability({ workspaceId: original.workspaceId, accountId: account.id,
      contentBodyId: original.contentBodyId, contentType: original.document.contentType,
      ...(sceneKey ? { sceneKey, ...(testGrantId ? { testGrantId } : {}) } : {}),
      page, size: sceneKey ? 1 : SCENE_PAGE_SIZE }, signal);
    return channelChoice(data, account, original);
  }

  async function filterPlatform(key: string) {
    if (key && !channels.value.some((item) => item.platformKey === key && !item.blocker)) return;
    platformFilter.value = key;
    accountQuery.value = "";
    await loadAccounts();
  }

  return { channels, platformFilter, platformQuery, directoryError, directoryLoading,
    accountPage, accountTotal, accountQuery, accounts, checks, accountLoading, accountError,
    morePlatforms: computed(() => platformPage.value * DIRECTORY_SIZE < platformTotal.value),
    nextPlatforms: () => loadPlatforms(platformPage.value + 1),
    pageSize: PAGE_SIZE, loadPlatforms, loadAccounts, filterPlatform, reset, inspect };
}
