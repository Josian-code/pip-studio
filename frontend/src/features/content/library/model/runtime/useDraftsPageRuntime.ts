import { computed, onMounted } from "vue";
import { storeToRefs } from "pinia";
import { useRouter } from "vue-router";

import { normalizePlatformKey } from "@/entities/platform";
import { listPlatformAccounts, switchAccount } from "@/features/account";
import {
  buildCommandIdempotencyKey,
  commandJson,
  confirmCommandForExecution,
  createCommand,
  resolveCommandContext,
} from "@/features/execution/command";
import type { PlatformId } from "@/features/execution/command";
import { deleteStickerDraft, listStickerDrafts } from "@/features/content/creation";
import {
  deleteAllArticleDrafts,
  deleteArticleDraft,
  getDrafts,
  getWorksLibraryWorkspace,
  saveWorksLibraryWorkspace,
} from "../../api";
import {
  isSocialWork,
  isStickerWork,
  publishSocialCreationOptionsForPlatform,
  resolvePublishTargetCandidates,
  resolveSocialWorkCreationTypeKey,
  resolveWorkCardTypeLabel,
  resolveWorkPlatformKey,
  resolveWorkTypeKey,
  resolveWorksCategoryKey,
  workTypeDefinitions,
  workTypeOptions,
} from "../../config/work-type.dictionary";
import { useContentLibraryStore } from "../state";
import type {
  DraftPublishAccountItem,
  DraftPublishTargetCandidateState,
  DraftsPayload,
  DraftWorkItem,
  FolderDropPosition,
  StickerDraft,
} from "../state";
import type {
  ContentLibraryRecord,
  WorksCategoryKey,
  WorksCategoryTab,
  WorksFolder,
  WorksFolderStorage,
  WorksLibraryEntry,
  WorksSortDirection,
  WorksSortKey,
  WorksViewMode,
} from "../../types";

type DraftsRuntimeRecord = ContentLibraryRecord;

interface RouterLike {
  push: (to: unknown) => unknown;
  replace: (to: unknown) => unknown;
}

interface NotifyLike {
  success?: ((message: string) => void) | undefined;
  error?: ((message: string) => void) | undefined;
  warning?: ((message: string) => void) | undefined;
}

interface DraftsPageRuntimeOptions {
  router?: RouterLike | undefined;
  openCreationLauncher?: (() => void) | undefined;
  refreshShellSession?: (() => Promise<unknown> | unknown) | undefined;
  notify?: NotifyLike | undefined;
}

interface WorksDragPayload {
  key?: string | undefined;
  kind?: "work" | "folder" | undefined;
}

interface FolderDragPayload {
  id?: string | undefined;
  kind?: "folder" | undefined;
}

interface StickerPlan {
  images?: unknown | undefined;
  title?: unknown | undefined;
  caption?: unknown | undefined;
}

interface StickerPlanImage extends ContentLibraryRecord {
  url?: string | undefined;
}

const WORKS_ARTICLE_TYPE_LABEL = workTypeDefinitions.article.label;
const WORKS_STICKER_TYPE_LABEL = "贴图";
const WORKS_STICKER_SOURCE_LABEL = "贴图";

const worksKindTabs = [
  { key: "article", label: WORKS_ARTICLE_TYPE_LABEL },
  { key: "sticker", label: WORKS_STICKER_TYPE_LABEL },
];

const WORK_DRAG_MIME = "application/x-pip-studio-work";
const FOLDER_DRAG_MIME = "application/x-pip-studio-folder";

function isRecord(value: unknown): value is DraftsRuntimeRecord {
  return value !== null && typeof value === "object";
}

function asRecord(value: unknown): DraftsRuntimeRecord {
  return isRecord(value) ? value : {};
}

function asDraftWorkItems(value: unknown): DraftWorkItem[] {
  return Array.isArray(value) ? (value as DraftWorkItem[]) : [];
}

function asStickerDrafts(value: unknown): StickerDraft[] {
  return Array.isArray(value) ? (value as StickerDraft[]) : [];
}

function getRedirectTo(error: unknown) {
  return isRecord(error) ? error["redirectTo"] : "";
}

function getErrorMessage(error: unknown, fallback: string) {
  if (!isRecord(error)) return fallback;
  return String(error["message"] || fallback);
}

function notifyMessage(value: unknown, fallback: string) {
  return String(value || fallback);
}

function formatWorkTime(value: unknown) {
  if (!value) return "";
  const date =
    typeof value === "string" || typeof value === "number" || value instanceof Date
      ? new Date(value)
      : new Date(String(value));
  if (Number.isNaN(date.getTime())) {
    return String(value)
      .replace("T", " ")
      .replace(/\.\d+Z?$/, "")
      .slice(0, 19);
  }
  const pad = (num: number) => String(num).padStart(2, "0");
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`;
}

function uniqueTags(tags: unknown[]) {
  const seen = new Set<string>();
  return tags
    .map((tag) => String(tag || "").trim())
    .filter((tag) => {
      if (!tag || seen.has(tag)) return false;
      seen.add(tag);
      return true;
    });
}

function isStickerDraft(item: unknown) {
  return isStickerWork(asRecord(item) as DraftWorkItem);
}

function articleWorkTags(item: DraftWorkItem) {
  const labels = Array.isArray(item?.qualityHumanizerLabels) ? item.qualityHumanizerLabels : [];
  return uniqueTags([
    item?.sourceTypeLabel || WORKS_ARTICLE_TYPE_LABEL,
    item?.statusLabel || item?.status,
    item?.qualityLabel,
    ...labels,
  ]).slice(0, 4);
}

function articleWorkSummary(item: DraftWorkItem) {
  return String(item?.summary || item?.qualityHumanizerSummary || "暂无摘要");
}

function worksCategoryLabel(item: DraftWorkItem) {
  return workTypeDefinitions[resolveWorkTypeKey(item)].label;
}

function worksStatusLabel(item: DraftWorkItem) {
  return String(item.statusLabel || item.status || (isStickerDraft(item) ? "编辑中" : "草稿"));
}

function toStorageScopeValue(value: unknown): string | number | null | undefined {
  if (typeof value === "string" || typeof value === "number") return value;
  return undefined;
}

function toAccountId(value: unknown): string {
  return typeof value === "string" || typeof value === "number" ? String(value) : "";
}

function accountPlatformKey(account: DraftPublishAccountItem | undefined): string {
  return normalizePlatformKey(account?.platformKey || account?.["platform"] || account?.["platformCode"] || "");
}

function normalizeFolders(value: unknown): WorksFolder[] {
  if (!Array.isArray(value)) return [];
  const seen = new Set<string>();
  return value
    .map((folder) => asRecord(folder))
    .map((folder) => ({
      id: String(folder["id"] || "").trim(),
      name: String(folder["name"] || "").trim(),
      parentId: String(folder["parentId"] || "").trim() || undefined,
      pinned: Boolean(folder["pinned"]),
      createdAt: String(folder["createdAt"] || ""),
      updatedAt: String(folder["updatedAt"] || folder["createdAt"] || ""),
    }))
    .filter((folder) => {
      if (!folder.id || !folder.name || seen.has(folder.id)) return false;
      seen.add(folder.id);
      return true;
    });
}

function normalizeIdOrder(value: unknown, validIds: Set<string>) {
  if (!Array.isArray(value)) return [];
  const seen = new Set<string>();
  return value
    .map((item) => String(item || "").trim())
    .filter((item) => {
      if (!item || seen.has(item) || !validIds.has(item)) return false;
      seen.add(item);
      return true;
    });
}

function normalizeWorkFolderMap(value: unknown, folderIds: Set<string>) {
  if (!isRecord(value)) return {};
  return Object.entries(value).reduce<Record<string, string>>((map, [workKey, folderId]) => {
    const normalizedWorkKey = String(workKey || "").trim();
    const normalizedFolderId = String(folderId || "").trim();
    if (normalizedWorkKey && folderIds.has(normalizedFolderId)) {
      map[normalizedWorkKey] = normalizedFolderId;
    }
    return map;
  }, {});
}

function folderSortValue(folder: WorksFolder) {
  return folder.updatedAt || folder.createdAt || "";
}

function getWorkDragPayload(event: DragEvent): WorksDragPayload {
  const raw =
    event.dataTransfer?.getData(WORK_DRAG_MIME) ||
    event.dataTransfer?.getData("application/json") ||
    event.dataTransfer?.getData("text/plain") ||
    "";
  if (!raw) return {};
  try {
    return JSON.parse(raw) as WorksDragPayload;
  } catch {
    return { key: raw };
  }
}

function getFolderDragPayload(event: DragEvent): FolderDragPayload {
  const raw = event.dataTransfer?.getData(FOLDER_DRAG_MIME) || "";
  if (!raw) return {};
  try {
    return JSON.parse(raw) as FolderDragPayload;
  } catch {
    return { id: raw, kind: "folder" };
  }
}

function getFolderDropPosition(event: DragEvent): FolderDropPosition {
  const currentTarget = event.currentTarget as HTMLElement | null;
  if (!currentTarget) return "inside";
  const rect = currentTarget.getBoundingClientRect();
  if (!rect.width) return "inside";
  const ratio = (event.clientX - rect.left) / rect.width;
  if (ratio < 0.25) return "before";
  if (ratio > 0.75) return "after";
  return "inside";
}

function normalizeSearchKeyword(value: unknown) {
  return String(value || "").trim().toLowerCase();
}

function workSearchText(item: DraftWorkItem) {
  return [
    item.title,
    articleWorkSummary(item),
    resolveWorkCardTypeLabel(item),
    item.sourceTypeLabel,
    item.statusLabel,
    item.status,
    item.qualityLabel,
    ...(Array.isArray(item.qualityHumanizerLabels) ? item.qualityHumanizerLabels : []),
  ]
    .map((value) => String(value || ""))
    .join(" ")
    .toLowerCase();
}

function folderSearchText(folder: WorksFolder) {
  return `${folder.name} ${folder.createdAt} ${folder.updatedAt}`.toLowerCase();
}

function workSortDate(item: DraftWorkItem, sortBy: WorksSortKey) {
  if (sortBy === "created") {
    return normalizedWorkCreatedAt(item);
  }
  return normalizedWorkUpdatedAt(item);
}

function normalizedWorkUpdatedAt(item: DraftWorkItem) {
  return String(item.updatedAt || item["updateTime"] || item["modifiedAt"] || item["createTime"] || item["createdAt"] || "");
}

function normalizedWorkCreatedAt(item: DraftWorkItem) {
  return String(item["createdAt"] || item["createTime"] || item["createdTime"] || normalizedWorkUpdatedAt(item));
}

function defaultGroupFolderName(target: DraftWorkItem, source: DraftWorkItem) {
  const targetTitle = String(
    target.title || (isStickerDraft(target) ? WORKS_STICKER_TYPE_LABEL : WORKS_ARTICLE_TYPE_LABEL)
  ).trim();
  const sourceTitle = String(
    source.title || (isStickerDraft(source) ? WORKS_STICKER_TYPE_LABEL : WORKS_ARTICLE_TYPE_LABEL)
  ).trim();
  const base = targetTitle || sourceTitle || "作品";
  return `${base.slice(0, 16)}等作品`;
}

function uniqueWorkKeys(workKeys: string[], allItems: DraftWorkItem[]) {
  const validKeys = new Set(allItems.map((item) => String(item.key || "")));
  const seen = new Set<string>();
  return workKeys.filter((workKey) => {
    const normalizedKey = String(workKey || "").trim();
    if (!normalizedKey || seen.has(normalizedKey) || !validKeys.has(normalizedKey)) return false;
    seen.add(normalizedKey);
    return true;
  });
}

export function useDraftsPageRuntime(options: DraftsPageRuntimeOptions = {}) {
  const router = options.router || useRouter();
  const openCreationLauncher = options.openCreationLauncher;
  const refreshShellSession = options.refreshShellSession || (async () => {});
  const notify = options.notify || {};
  const contentLibraryStore = useContentLibraryStore();
  contentLibraryStore.resetDraftsState();
  const { draftsActiveWorksKind, draftsState } = storeToRefs(contentLibraryStore);
  const activeWorksKind = draftsActiveWorksKind;
  const state = draftsState.value;

  const articleDrafts = computed(() => asDraftWorkItems(state.payload?.drafts));

  const stickerDraftItems = computed(() =>
    state.stickerDrafts.map((draft) => {
      const plan = asRecord(draft.plan) as StickerPlan;
      const images = (Array.isArray(plan.images) ? plan.images : []) as StickerPlanImage[];
      const generatedCount = images.filter((item) => item?.url).length;
      const cover = String(images.find((item) => item?.url)?.url || "");
      return {
        id: draft.id,
        key: `sticker-${draft.id}`,
        contentKind: "sticker",
        contentType: "stickerPost",
        title: String(plan.title || `未命名${WORKS_STICKER_TYPE_LABEL}`),
        summary: String(plan.caption || `${images.length || 1} 张图片规划，已生成 ${generatedCount} 张。`),
        coverUrl: cover,
        platformKey: "wechat-official",
        sourceTypeLabel: WORKS_STICKER_SOURCE_LABEL,
        socialCreationType: "sticker",
        socialPlatformKey: "wechat-official",
        statusLabel: generatedCount >= images.length && images.length ? "待发布" : "编辑中",
        updatedAt: String(draft.updatedAt || draft.createdAt || ""),
        createdAt: String(draft.createdAt || draft.updatedAt || ""),
        workType: "social",
      } satisfies DraftWorkItem;
    })
  );

  const stickerWorkItems = computed(() => stickerDraftItems.value);

  const articleWorkItems = computed(() =>
    articleDrafts.value
      .map(
        (item): DraftWorkItem => ({
          ...item,
          key: `article-${item.id}`,
          contentKind: "article",
          updatedAt: normalizedWorkUpdatedAt(item),
          createdAt: normalizedWorkCreatedAt(item),
        })
      )
      .sort((left, right) => String(right.updatedAt || "").localeCompare(String(left.updatedAt || "")))
  );

  const currentWorks = computed(() =>
    activeWorksKind.value === "sticker" ? stickerWorkItems.value : articleWorkItems.value
  );
  const currentWorksCount = computed(() => currentWorks.value.length);
  const activeWorksKindLabel = computed(
    () => worksKindTabs.find((item) => item.key === activeWorksKind.value)?.label || "作品"
  );
  const deleteBusy = computed(() => state.deletingAll || Boolean(state.deletingId));
  const deleteConfirmTitle = computed(() => {
    if (state.deleteConfirm.mode === "all") {
      return `删除全部${activeWorksKindLabel.value}作品？`;
    }
    const item = state.deleteConfirm.item;
    return isStickerDraft(item) ? "删除这条公众号贴图？" : "删除这篇公众号文章？";
  });
  const deleteConfirmDescription = computed(() => {
    if (state.deleteConfirm.mode === "all") {
      return `只会删除当前选中的“${activeWorksKindLabel.value}”作品，不会影响另一个作品类型。`;
    }
    const item = state.deleteConfirm.item;
    return isStickerDraft(item)
      ? "删除后这条公众号贴图草稿会从我的作品里移除。"
      : "删除后已保存的版本和关联任务记录也会一起删除。";
  });
  const deleteConfirmMeta = computed(() => {
    if (state.deleteConfirm.mode === "all") {
      return `${currentWorksCount.value} 个${activeWorksKindLabel.value}作品`;
    }
    return String(
      state.deleteConfirm.item?.["title"] ||
        (isStickerDraft(state.deleteConfirm.item) ? "未命名公众号贴图" : "未命名图文")
    );
  });

  const displayDrafts = computed(() =>
    [...stickerDraftItems.value, ...articleWorkItems.value].sort((left, right) =>
      String(right.updatedAt || "").localeCompare(String(left.updatedAt || ""))
    )
  );

  const totalDraftCount = computed(() => displayDrafts.value.length);
  const allWorkItems = computed(() => displayDrafts.value);
  const activeFolder = computed(() => state.folders.find((folder) => folder.id === state.activeFolderId) || null);
  const currentFolderId = computed(() => activeFolder.value?.id || "");
  const activeFolderPath = computed(() => {
    const path: WorksFolder[] = [];
    const visited = new Set<string>();
    let cursor = activeFolder.value;
    while (cursor && !visited.has(cursor.id)) {
      path.unshift(cursor);
      visited.add(cursor.id);
      cursor = cursor.parentId ? state.folders.find((folder) => folder.id === cursor?.parentId) || null : null;
    }
    return path;
  });
  const rootWorkItems = computed(() => allWorkItems.value.filter((item) => !state.workFolderMap[String(item.key || "")]));
  const activeFolderWorkItems = computed(() =>
    allWorkItems.value.filter((item) => state.workFolderMap[String(item.key || "")] === state.activeFolderId)
  );
  const searchKeyword = computed(() => normalizeSearchKeyword(state.searchText));
  const allWorkIndexMap = computed(
    () => new Map(allWorkItems.value.map((item, index) => [String(item.key || item.id || ""), index]))
  );

  function filterWorksBySearch(items: DraftWorkItem[]) {
    const keyword = searchKeyword.value;
    if (!keyword) return items;
    return items.filter((item) => workSearchText(item).includes(keyword));
  }

  function filterWorksByCategory(items: DraftWorkItem[]) {
    if (state.activeCategory === "all") return items;
    if (state.activeCategory === "favorite") {
      const favoriteKeys = new Set(state.favoriteWorkKeys);
      return items.filter((item) => favoriteKeys.has(String(item.key || "")));
    }
    if (state.activeCategory === "social") {
      return items.filter((item) => {
        if (resolveWorksCategoryKey(item) !== "social") return false;
        if (state.activeSocialPlatform !== "all" && resolveWorkPlatformKey(item) !== state.activeSocialPlatform) return false;
        if (state.activeSocialContentType === "all") return true;
        return resolveSocialWorkCreationTypeKey(item) === state.activeSocialContentType;
      });
    }
    return items.filter((item) => resolveWorksCategoryKey(item) === state.activeCategory);
  }

  function sortWorks(items: DraftWorkItem[]) {
    return [...items].sort((left, right) => {
      let result: number;
      if (state.sortBy === "title") {
        result = String(left.title || "").localeCompare(String(right.title || ""), "zh-CN");
        return state.sortDirection === "asc" ? result : -result;
      }
      if (state.sortBy === "updated" || state.sortBy === "created") {
        result = workSortDate(left, state.sortBy).localeCompare(workSortDate(right, state.sortBy));
      } else {
        const customOrderIndex = new Map(state.workOrderKeys.map((key, index) => [key, index]));
        const leftKey = String(left.key || left.id || "");
        const rightKey = String(right.key || right.id || "");
        const leftIndex = customOrderIndex.has(leftKey)
          ? Number(customOrderIndex.get(leftKey))
          : Number.MAX_SAFE_INTEGER + Number(allWorkIndexMap.value.get(leftKey) || 0);
        const rightIndex = customOrderIndex.has(rightKey)
          ? Number(customOrderIndex.get(rightKey))
          : Number.MAX_SAFE_INTEGER + Number(allWorkIndexMap.value.get(rightKey) || 0);
        result = leftIndex - rightIndex;
        return result;
      }
      return state.sortDirection === "desc" ? -result : result;
    });
  }

  function sortFolders(folders: WorksFolder[]) {
    const orderIndex = new Map(state.folderOrderIds.map((id, index) => [id, index]));
    return [...folders].sort((left, right) => {
      if (left.pinned !== right.pinned) return left.pinned ? -1 : 1;
      const leftOrder = orderIndex.has(left.id) ? Number(orderIndex.get(left.id)) : Number.MAX_SAFE_INTEGER;
      const rightOrder = orderIndex.has(right.id) ? Number(orderIndex.get(right.id)) : Number.MAX_SAFE_INTEGER;
      if (leftOrder !== rightOrder) return leftOrder - rightOrder;
      return folderSortValue(right).localeCompare(folderSortValue(left));
    });
  }

  const visibleWorkItems = computed(() => {
    const items =
      state.activeCategory === "favorite"
        ? allWorkItems.value
        : activeFolder.value
          ? activeFolderWorkItems.value
          : rootWorkItems.value;
    return sortWorks(filterWorksBySearch(filterWorksByCategory(items)));
  });
  const folderWorkCountMap = computed(() =>
    allWorkItems.value.reduce<Record<string, number>>((map, item) => {
      const folderId = state.workFolderMap[String(item.key || "")];
      if (folderId) map[folderId] = (map[folderId] || 0) + 1;
      return map;
    }, {})
  );
  const visibleFolders = computed(() => {
    if (state.activeCategory !== "all") return [];
    const folders = sortFolders(
      state.folders.filter((folder) => String(folder.parentId || "") === currentFolderId.value)
    );
    const keyword = searchKeyword.value;
    if (!keyword) return folders;
    return folders.filter((folder) => folderSearchText(folder).includes(keyword));
  });
  const worksCategoryTabs = computed<WorksCategoryTab[]>(() => [
    { key: "all", label: "全部", count: allWorkItems.value.length },
    {
      key: "favorite",
      label: "收藏",
      count: state.favoriteWorkKeys.length,
    },
    ...workTypeOptions.map((item) => ({
      key: item.categoryKey,
      label: item.label,
      count: allWorkItems.value.filter((work) => resolveWorksCategoryKey(work) === item.categoryKey).length,
    })),
  ]);
  const worksLibraryEntries = computed<WorksLibraryEntry[]>(() => [
    ...visibleFolders.value.map((folder) => ({
      id: folder.id,
      key: `folder-${folder.id}`,
      kind: "folder" as const,
      folder,
      title: folder.name,
      summary: `${folderWorkCountMap.value[folder.id] || 0} 个作品`,
      categoryLabel: "文件夹",
      statusLabel: "拖入管理",
      updatedAt: folder.updatedAt,
      workCount: folderWorkCountMap.value[folder.id] || 0,
    })),
    ...visibleWorkItems.value.map((item) => ({
      id: String(item.key || item.id || ""),
      key: String(item.key || item.id || ""),
      kind: "work" as const,
      item,
      title: String(item.title || (isStickerDraft(item) ? `未命名${WORKS_STICKER_TYPE_LABEL}` : "未命名图文")),
      summary: articleWorkSummary(item),
      categoryLabel: worksCategoryLabel(item),
      statusLabel: worksStatusLabel(item),
      updatedAt: String(item.updatedAt || ""),
    })),
  ]);
  const worksLibraryEmptyDescription = computed(() => {
    if (searchKeyword.value) return "没有匹配的作品";
    if (activeFolder.value) return "这个文件夹里还没有作品";
    if (state.activeCategory === "favorite") return "暂无收藏作品";
    if (state.activeCategory === "article") return `暂无未归档的${workTypeDefinitions.article.label}作品`;
    if (state.activeCategory === "social") return `暂无未归档的${workTypeDefinitions.social.label}作品`;
    if (state.activeCategory === "image") return `暂无未归档的${workTypeDefinitions.image.label}作品`;
    if (state.activeCategory === "video") return "暂无视频作品";
    if (state.activeCategory === "music") return "暂无音乐作品";
    return "暂无作品";
  });

  function workspaceIdFromPayload() {
    const payloadRecord = asRecord(state.payload);
    const session = asRecord(state.payload?.session);
    return toStorageScopeValue(
      payloadRecord["workspaceId"] ||
        payloadRecord["activeWorkspaceId"] ||
        session["workspaceId"] ||
        session["activeWorkspaceId"]
    );
  }

  async function loadPlatformAccounts() {
    state.platformAccountsLoading = true;
    state.platformAccountsError = "";
    try {
      const result = await listPlatformAccounts(workspaceIdFromPayload());
      state.platformAccounts = asDraftPublishAccounts(result?.accounts);
    } catch (error) {
      state.platformAccounts = [];
      state.platformAccountsError = getErrorMessage(error, "平台账号列表加载失败");
    } finally {
      state.platformAccountsLoading = false;
    }
  }

  function asDraftPublishAccounts(value: unknown): DraftPublishAccountItem[] {
    if (!Array.isArray(value)) return [];
    return value
      .map((account) => asRecord(account) as DraftPublishAccountItem)
      .filter((account) => toAccountId(account.id));
  }

  function accountOptionsForPlatform(platformKey: string) {
    const normalizedPlatformKey = normalizePlatformKey(platformKey);
    return state.platformAccounts.filter((account) => accountPlatformKey(account) === normalizedPlatformKey);
  }

  function firstAccountIdForPlatform(platformKey: string) {
    const accounts = accountOptionsForPlatform(platformKey);
    return toAccountId(accounts.find((account) => account.active)?.id || accounts[0]?.id);
  }

  function normalizePublishCandidates(candidates: DraftPublishTargetCandidateState[]) {
    return candidates
      .map((candidate) => ({
        platformKey: normalizePlatformKey(candidate.platformKey),
        creationType: String(candidate.creationType || ""),
        preferred: Boolean(candidate.preferred),
      }))
      .filter((candidate) => {
        if (!candidate.platformKey || !candidate.creationType || candidate.creationType === "all") return false;
        return publishSocialCreationOptionsForPlatform(candidate.platformKey).some(
          (item) => item.key === candidate.creationType
        );
      });
  }

  function closePublishTargetPicker(force = false) {
    if (state.publishTargetSubmitting && !force) return;
    state.publishTargetPicker = {
      open: false,
      workKey: "",
      contentItemId: "",
      title: "",
      mode: "",
      lockedPlatform: false,
      lockedCreationType: false,
      platformKey: "",
      creationType: "",
      accountId: "",
      candidates: [],
    };
  }

  function currentFolderStateSnapshot(): WorksFolderStorage {
    return {
      folders: state.folders,
      folderOrderIds: state.folderOrderIds,
      favoriteWorkKeys: state.favoriteWorkKeys,
      workOrderKeys: state.workOrderKeys,
      workFolderMap: state.workFolderMap,
    };
  }

  function applyFolderState(storage: WorksFolderStorage | null | undefined) {
    const folders = normalizeFolders(storage?.folders);
    const folderIds = new Set(folders.map((folder) => folder.id));
    state.folders = folders;
    state.folderOrderIds = normalizeIdOrder(storage?.folderOrderIds, folderIds);
    state.favoriteWorkKeys = uniqueWorkKeys(
      Array.isArray(storage?.favoriteWorkKeys) ? storage.favoriteWorkKeys : [],
      allWorkItems.value
    );
    state.workFolderMap = normalizeWorkFolderMap(storage?.workFolderMap, folderIds);
    state.workOrderKeys = uniqueWorkKeys(
      Array.isArray(storage?.workOrderKeys) ? storage.workOrderKeys : [],
      allWorkItems.value
    );
  }

  function saveFolderState() {
    if (!state.payload) return;
    void saveWorksLibraryWorkspace(currentFolderStateSnapshot()).catch((error: unknown) => {
      notify.error?.(getErrorMessage(error, "作品库状态保存失败"));
    });
  }

  async function loadFolderState() {
    if (!state.payload) return;
    applyFolderState(await getWorksLibraryWorkspace());
  }

  function pruneMissingWorkFolderMap() {
    const workKeys = new Set(allWorkItems.value.map((item) => String(item.key || "")));
    const nextMap = Object.entries(state.workFolderMap).reduce<Record<string, string>>((map, [workKey, folderId]) => {
      if (workKeys.has(workKey) && state.folders.some((folder) => folder.id === folderId)) {
        map[workKey] = folderId;
      }
      return map;
    }, {});
    state.workFolderMap = nextMap;
    state.workOrderKeys = uniqueWorkKeys(
      [...state.workOrderKeys, ...allWorkItems.value.map((item) => String(item.key || ""))],
      allWorkItems.value
    );
    state.favoriteWorkKeys = uniqueWorkKeys(state.favoriteWorkKeys, allWorkItems.value);
    saveFolderState();
  }

  async function load() {
    state.loading = true;
    state.error = "";
    try {
      state.payload = await getDrafts();
      state.stickerDrafts = asStickerDrafts(listStickerDrafts());
      await loadFolderState();
      pruneMissingWorkFolderMap();
      await Promise.all([loadPlatformAccounts(), refreshShellSession()]);
    } catch (error) {
      const redirect = getRedirectTo(error);
      if (redirect) {
        router.replace(redirect);
        return;
      }
      state.error = getErrorMessage(error, "草稿列表加载失败");
    } finally {
      state.loading = false;
    }
  }

  function workContentItemId(item: DraftWorkItem) {
    return item["contentItemId"] || item.stickerDraftId || item.draftId || item.articleId || item.id;
  }

  function openDraft(item: DraftWorkItem) {
    const contentItemId = workContentItemId(item);
    if (!contentItemId) {
      notify.error?.("这条作品缺少统一创作所需的内容 ID");
      return;
    }
    router.push({ path: "/creation", query: { itemId: String(contentItemId) } });
  }

  /** 旧作品进入明确空间的迁移审阅，不猜测文章 ID、不切换全局激活账号或发送。 */
  function reviewLegacyWork(item: DraftWorkItem) {
    const contentItemId = item["contentItemId"] || item.stickerDraftId;
    const workspaceId = workspaceIdFromPayload();
    if (!contentItemId || !workspaceId) {
      notify.error?.("这条作品缺少明确的空间或内容资产 ID，请先在原编辑器保存");
      return;
    }
    void router.push({ path: "/creation/migrate", query: { workspaceId, contentItemId: String(contentItemId) } });
  }

  function publishWork(item: DraftWorkItem) {
    const contentItemId = workContentItemId(item);
    if (!contentItemId) {
      notify.error?.("这条作品缺少发布所需的内容 ID");
      return;
    }
    const candidates = normalizePublishCandidates(resolvePublishTargetCandidates(item));
    const firstCandidate = candidates.find((candidate) => candidate.preferred) || candidates[0];
    if (!firstCandidate) {
      notify.error?.("当前作品没有匹配的发布平台和创作类型");
      return;
    }

    const locked = isSocialWork(item);
    state.publishTargetPicker = {
      open: true,
      workKey: String(item.key || item.id || ""),
      contentItemId: String(contentItemId),
      title: String(item.title || (isStickerDraft(item) ? "未命名贴图" : "未命名作品")),
      mode: locked ? "social" : "generic",
      lockedPlatform: locked,
      lockedCreationType: locked,
      platformKey: firstCandidate.platformKey,
      creationType: firstCandidate.creationType,
      accountId: firstAccountIdForPlatform(firstCandidate.platformKey),
      candidates,
    };
  }

  function updatePublishTargetPlatform(value: string) {
    if (state.publishTargetPicker.lockedPlatform) return;
    const platformKey = normalizePlatformKey(value);
    const candidates = state.publishTargetPicker.candidates.filter((candidate) => candidate.platformKey === platformKey);
    const nextCandidate =
      candidates.find((candidate) => candidate.creationType === state.publishTargetPicker.creationType) || candidates[0];
    if (!nextCandidate) return;
    state.publishTargetPicker.platformKey = nextCandidate.platformKey;
    state.publishTargetPicker.creationType = nextCandidate.creationType;
    state.publishTargetPicker.accountId = firstAccountIdForPlatform(nextCandidate.platformKey);
  }

  function updatePublishTargetCreationType(value: string) {
    if (state.publishTargetPicker.lockedCreationType) return;
    const creationType = String(value || "");
    const supported = state.publishTargetPicker.candidates.some(
      (candidate) =>
        candidate.platformKey === state.publishTargetPicker.platformKey && candidate.creationType === creationType
    );
    if (!supported) return;
    state.publishTargetPicker.creationType = creationType;
  }

  function updatePublishTargetAccount(value: string) {
    const accountId = toAccountId(value);
    if (!accountId) return;
    const exists = accountOptionsForPlatform(state.publishTargetPicker.platformKey).some(
      (account) => toAccountId(account.id) === accountId
    );
    if (exists) state.publishTargetPicker.accountId = accountId;
  }

  function openPublishAccountSettings() {
    const query: Record<string, string> = { section: "accounts" };
    if (state.publishTargetPicker.platformKey === "wechat-official") {
      query["mode"] = "new";
      if (state.publishTargetPicker.creationType === "sticker") {
        query["configTab"] = "sticker";
      }
    }
    router.push({ path: "/settings", query });
  }

  async function confirmPublishTarget() {
    const picker = state.publishTargetPicker;
    if (!picker.open || state.publishTargetSubmitting) return;
    if (!picker.contentItemId) {
      notify.error?.("这条作品缺少发布所需的内容 ID");
      return;
    }
    if (!picker.accountId) {
      notify.warning?.("请选择发布账号");
      return;
    }

    state.publishTargetSubmitting = true;
    try {
      await switchAccount(picker.accountId);
      await refreshShellSession();
      const targetItem = allWorkItems.value.find((item) => String(item.key || item.id || "") === picker.workKey);
      const query = {
        contentItemId: picker.contentItemId,
        platformAccountId: picker.accountId,
        platformKey: picker.platformKey,
        creationType: picker.creationType,
      };
      const targetRoute = { path: "/creation", query: { itemId: picker.contentItemId } };
      closePublishTargetPicker(true);
      await router.push(targetRoute);
    } catch (error) {
      notify.error?.(getErrorMessage(error, "发布账号切换失败"));
    } finally {
      state.publishTargetSubmitting = false;
    }
  }

  function toggleFavoriteWork(item: DraftWorkItem) {
    const workKey = String(item.key || "");
    if (!workKey) return;
    const isFavorite = state.favoriteWorkKeys.includes(workKey);
    state.favoriteWorkKeys = isFavorite
      ? state.favoriteWorkKeys.filter((key) => key !== workKey)
      : [workKey, ...state.favoriteWorkKeys];
    saveFolderState();
    notify.success?.(isFavorite ? "已取消收藏" : "作品已收藏");
  }

  function updateWorksCategory(value: WorksCategoryKey) {
    state.activeCategory = value;
    if (value === "favorite") {
      state.activeFolderId = "";
    }
    if (value !== "social") {
      state.activeSocialContentType = "all";
    }
  }

  function updateSearchText(value: string) {
    state.searchText = value;
  }

  function updateWorksSortBy(value: WorksSortKey) {
    state.sortBy = value;
    if (value === "title" || value === "custom") {
      state.sortDirection = "asc";
      return;
    }
    state.sortDirection = "desc";
  }

  function updateWorksSortDirection(value: WorksSortDirection) {
    if (state.sortBy === "custom") {
      state.sortDirection = "asc";
      return;
    }
    state.sortDirection = value;
  }

  function updateWorksViewMode(value: WorksViewMode) {
    state.viewMode = value;
  }

  function updateWorksSocialPlatform(value: string) {
    state.activeSocialPlatform = value === "all" ? "all" : normalizePlatformKey(value);
    state.activeSocialContentType = "all";
  }

  function updateWorksSocialContentType(value: string) {
    state.activeSocialContentType = String(value || "all");
  }

  function createWork() {
    if (openCreationLauncher) {
      openCreationLauncher();
      return;
    }
    router.push({ path: "/creation" });
  }

  function folderParentId() {
    return activeFolder.value?.id || undefined;
  }

  function insertFolder(name: string, workKeys: string[] = []) {
    const now = new Date().toISOString();
    const folder = {
      id: `folder-${Date.now()}`,
      name,
      parentId: folderParentId(),
      pinned: false,
      createdAt: now,
      updatedAt: now,
    };
    state.folders = [folder, ...state.folders];
    state.folderOrderIds = [folder.id, ...state.folderOrderIds.filter((id) => id !== folder.id)];
    if (workKeys.length) {
      state.workFolderMap = workKeys.reduce(
        (map, workKey) => ({
          ...map,
          [workKey]: folder.id,
        }),
        { ...state.workFolderMap }
      );
    }
    state.activeCategory = "all";
    saveFolderState();
    return folder;
  }

  function createFolder() {
    const siblingCount = state.folders.filter((folder) => String(folder.parentId || "") === currentFolderId.value).length;
    state.folderComposer = {
      open: true,
      mode: "create",
      name: `新建文件夹 ${siblingCount + 1}`,
      pendingWorkKeys: [],
    };
  }

  function closeFolderComposer() {
    state.folderComposer = {
      open: false,
      mode: "",
      name: "",
      pendingWorkKeys: [],
    };
  }

  function updateFolderComposerName(value: string) {
    state.folderComposer.name = value;
  }

  function confirmFolderComposer() {
    const name = state.folderComposer.name.trim();
    if (!name) {
      notify.error?.("请输入文件夹名称");
      return;
    }
    const mode = state.folderComposer.mode;
    const workKeys = uniqueWorkKeys(state.folderComposer.pendingWorkKeys, allWorkItems.value);
    closeFolderComposer();
    const folder = insertFolder(name, workKeys);
    if (mode === "group" && workKeys.length) {
      state.activeFolderId = folder.id;
      notify.success?.(`已创建文件夹并归入 ${workKeys.length} 个作品`);
      return;
    }
    notify.success?.("文件夹已创建");
  }

  function renameFolder(folder: WorksFolder, name: string) {
    const nextName = name.trim();
    if (!folder.id || !nextName || nextName === folder.name) return;
    const now = new Date().toISOString();
    state.folders = state.folders.map((item) =>
      item.id === folder.id ? { ...item, name: nextName, updatedAt: now } : item
    );
    saveFolderState();
    notify.success?.("文件夹已重命名");
  }

  function collectFolderTreeIds(folderId: string) {
    const collected = new Set<string>();
    const walk = (id: string) => {
      if (!id || collected.has(id)) return;
      collected.add(id);
      state.folders
        .filter((folder) => folder.parentId === id)
        .forEach((folder) => walk(folder.id));
    };
    walk(folderId);
    return collected;
  }

  function canMoveFolderToParent(sourceId: string, targetParentId: string) {
    if (!sourceId) return false;
    if (sourceId === targetParentId) return false;
    return !collectFolderTreeIds(sourceId).has(targetParentId);
  }

  function deleteFolder(folder: WorksFolder) {
    if (!folder.id) return;
    const folderIds = collectFolderTreeIds(folder.id);
    state.folders = state.folders.filter((item) => !folderIds.has(item.id));
    state.folderOrderIds = state.folderOrderIds.filter((id) => !folderIds.has(id));
    state.workFolderMap = Object.entries(state.workFolderMap).reduce<Record<string, string>>((map, [workKey, folderId]) => {
      if (!folderIds.has(folderId)) map[workKey] = folderId;
      return map;
    }, {});
    if (folderIds.has(state.activeFolderId)) {
      state.activeFolderId = "";
    }
    saveFolderState();
    notify.success?.("文件夹已删除，作品已回到根目录");
  }

  function toggleFolderPinned(folder: WorksFolder) {
    if (!folder.id) return;
    const now = new Date().toISOString();
    state.folders = state.folders.map((item) =>
      item.id === folder.id ? { ...item, pinned: !item.pinned, updatedAt: now } : item
    );
    saveFolderState();
    notify.success?.(folder.pinned ? "已取消置顶" : "文件夹已置顶");
  }

  function moveWorkToFolder(item: DraftWorkItem, folderId: string | null) {
    const workKey = String(item.key || "");
    if (!workKey) return;
    const targetFolderId = String(folderId || "").trim();
    const currentFolderId = state.workFolderMap[workKey] || "";
    if (targetFolderId === currentFolderId) return;
    if (targetFolderId && !state.folders.some((folder) => folder.id === targetFolderId)) {
      notify.error?.("目标文件夹不存在");
      return;
    }

    const nextMap = { ...state.workFolderMap };
    if (targetFolderId) {
      nextMap[workKey] = targetFolderId;
    } else {
      delete nextMap[workKey];
    }
    state.workFolderMap = nextMap;

    const now = new Date().toISOString();
    state.folders = state.folders.map((folder) =>
      folder.id === targetFolderId || folder.id === currentFolderId ? { ...folder, updatedAt: now } : folder
    );
    saveFolderState();
    const targetFolder = state.folders.find((folder) => folder.id === targetFolderId);
    notify.success?.(targetFolder ? `作品已移动到${targetFolder.name}` : "作品已移动到根目录");
  }

  function openFolder(folder: WorksFolder) {
    state.activeFolderId = folder.id;
  }

  function closeFolder() {
    state.activeFolderId = "";
  }

  function clearFolderDragTarget() {
    state.dragOverFolderId = "";
    state.dragOverFolderPosition = "";
    state.dragOverFolderSortId = "";
  }

  function clearDragState() {
    state.dragWorkKey = "";
    state.dragFolderId = "";
    clearFolderDragTarget();
    state.dragOverWorkKey = "";
  }

  function updateFolderDragTarget(event: DragEvent, folder: WorksFolder) {
    event.preventDefault();
    const folderDragId = String(getFolderDragPayload(event).id || state.dragFolderId || "");
    if (folderDragId) {
      if (folderDragId === folder.id) {
        clearFolderDragTarget();
        return;
      }

      const position = getFolderDropPosition(event);
      const targetParentId = String(folder.parentId || "");
      if (position === "inside" && canMoveFolderToParent(folderDragId, folder.id)) {
        state.dragOverFolderId = folder.id;
        state.dragOverFolderPosition = "inside";
        state.dragOverFolderSortId = "";
      } else if (position !== "inside" && canMoveFolderToParent(folderDragId, targetParentId)) {
        state.dragOverFolderId = "";
        state.dragOverFolderPosition = position;
        state.dragOverFolderSortId = folder.id;
      } else {
        clearFolderDragTarget();
      }
    } else {
      state.dragOverFolderId = folder.id;
      state.dragOverFolderPosition = "inside";
      state.dragOverFolderSortId = "";
    }
    if (event.dataTransfer) event.dataTransfer.dropEffect = "move";
  }

  function handleWorkDragStart(event: DragEvent, item: DraftWorkItem) {
    const workKey = String(item.key || "");
    if (!workKey || !event.dataTransfer) return;
    state.dragWorkKey = workKey;
    event.dataTransfer.effectAllowed = "move";
    event.dataTransfer.setData(WORK_DRAG_MIME, JSON.stringify({ kind: "work", key: workKey }));
    event.dataTransfer.setData("text/plain", workKey);
  }

  function handleWorkDragEnd() {
    clearDragState();
  }

  function reorderFolder(sourceId: string, targetId: string, position: "before" | "after" = "before") {
    if (!sourceId || !targetId || sourceId === targetId) return;
    const sourceFolder = state.folders.find((folder) => folder.id === sourceId);
    const targetFolder = state.folders.find((folder) => folder.id === targetId);
    if (!sourceFolder || !targetFolder) return;
    const targetParentId = String(targetFolder.parentId || "");
    if (!canMoveFolderToParent(sourceId, targetParentId)) return;

    const now = new Date().toISOString();
    const nextFolders = state.folders.map((folder) =>
      folder.id === sourceId ? { ...folder, parentId: targetParentId || undefined, updatedAt: now } : folder
    );
    const siblingIds = sortFolders(
      nextFolders.filter((folder) => String(folder.parentId || "") === targetParentId)
    ).map((folder) => folder.id);
    const nextSiblingIds = siblingIds.filter((id) => id !== sourceId);
    const targetIndex = nextSiblingIds.indexOf(targetId);
    const insertIndex = targetIndex < 0 ? nextSiblingIds.length : targetIndex + (position === "after" ? 1 : 0);
    nextSiblingIds.splice(insertIndex, 0, sourceId);
    const siblingIdSet = new Set(siblingIds);
    state.folders = nextFolders;
    state.folderOrderIds = [...nextSiblingIds, ...state.folderOrderIds.filter((id) => !siblingIdSet.has(id))];
    saveFolderState();
  }

  function moveFolderIntoFolder(sourceId: string, targetId: string) {
    if (!sourceId || !targetId || sourceId === targetId) return false;
    const sourceFolder = state.folders.find((folder) => folder.id === sourceId);
    const targetFolder = state.folders.find((folder) => folder.id === targetId);
    if (!sourceFolder || !targetFolder || !canMoveFolderToParent(sourceId, targetId)) return false;
    if (String(sourceFolder.parentId || "") === targetId) return false;

    const now = new Date().toISOString();
    state.folders = state.folders.map((folder) => {
      if (folder.id === sourceId) return { ...folder, parentId: targetId, updatedAt: now };
      if (folder.id === targetId) return { ...folder, updatedAt: now };
      return folder;
    });
    state.folderOrderIds = [sourceId, ...state.folderOrderIds.filter((id) => id !== sourceId)];
    saveFolderState();
    notify.success?.(`文件夹已移入${targetFolder.name}`);
    return true;
  }

  function reorderWork(sourceKey: string, targetKey: string) {
    if (!sourceKey || !targetKey || sourceKey === targetKey) return;
    const visibleKeys = visibleWorkItems.value.map((item) => String(item.key || item.id || "")).filter(Boolean);
    const nextVisibleKeys = visibleKeys.filter((key) => key !== sourceKey);
    const targetIndex = nextVisibleKeys.indexOf(targetKey);
    nextVisibleKeys.splice(targetIndex < 0 ? nextVisibleKeys.length : targetIndex, 0, sourceKey);
    const visibleKeySet = new Set(visibleKeys);
    state.workOrderKeys = [
      ...nextVisibleKeys,
      ...state.workOrderKeys.filter((key) => !visibleKeySet.has(key)),
      ...allWorkItems.value
        .map((item) => String(item.key || ""))
        .filter((key) => key && !visibleKeySet.has(key) && !state.workOrderKeys.includes(key)),
    ];
    saveFolderState();
  }

  function handleFolderDragStart(event: DragEvent, folder: WorksFolder) {
    if (!folder.id || !event.dataTransfer) return;
    state.dragFolderId = folder.id;
    event.dataTransfer.effectAllowed = "move";
    event.dataTransfer.setData(FOLDER_DRAG_MIME, JSON.stringify({ kind: "folder", id: folder.id }));
    event.dataTransfer.setData("text/plain", folder.id);
  }

  function handleFolderDragEnd() {
    clearDragState();
  }

  function handleFolderDragEnter(event: DragEvent, folder: WorksFolder) {
    updateFolderDragTarget(event, folder);
  }

  function handleFolderDragLeave(event: DragEvent, folder: WorksFolder) {
    const currentTarget = event.currentTarget as HTMLElement | null;
    const relatedTarget = event.relatedTarget as Node | null;
    if (currentTarget && relatedTarget && currentTarget.contains(relatedTarget)) return;
    if (state.dragOverFolderId === folder.id) {
      state.dragOverFolderId = "";
      state.dragOverFolderPosition = "";
    }
    if (state.dragOverFolderSortId === folder.id) {
      state.dragOverFolderSortId = "";
      state.dragOverFolderPosition = "";
    }
  }

  function handleFolderDragOver(event: DragEvent, folder: WorksFolder) {
    updateFolderDragTarget(event, folder);
  }

  function handleFolderDrop(event: DragEvent, folder: WorksFolder) {
    event.preventDefault();
    const folderDragId = String(getFolderDragPayload(event).id || state.dragFolderId || "");
    if (folderDragId) {
      const position = state.dragOverFolderPosition || getFolderDropPosition(event);
      if (position === "inside") {
        moveFolderIntoFolder(folderDragId, folder.id);
      } else {
        reorderFolder(folderDragId, folder.id, position === "after" ? "after" : "before");
      }
      clearDragState();
      return;
    }

    const workKey = String(getWorkDragPayload(event).key || state.dragWorkKey || "");
    clearDragState();
    if (!workKey || !allWorkItems.value.some((item) => String(item.key || "") === workKey)) return;
    const now = new Date().toISOString();
    state.workFolderMap = {
      ...state.workFolderMap,
      [workKey]: folder.id,
    };
    state.folders = state.folders.map((item) => (item.id === folder.id ? { ...item, updatedAt: now } : item));
    saveFolderState();
    notify.success?.("作品已移入文件夹");
  }

  function handleWorkDragEnter(event: DragEvent, target: DraftWorkItem) {
    const targetKey = String(target.key || "");
    if (!state.dragWorkKey || !targetKey || state.dragWorkKey === targetKey) return;
    event.preventDefault();
    state.dragOverWorkKey = targetKey;
    if (event.dataTransfer) event.dataTransfer.dropEffect = "move";
  }

  function handleWorkDragLeave(event: DragEvent, target: DraftWorkItem) {
    const currentTarget = event.currentTarget as HTMLElement | null;
    const relatedTarget = event.relatedTarget as Node | null;
    if (currentTarget && relatedTarget && currentTarget.contains(relatedTarget)) return;
    const targetKey = String(target.key || "");
    if (state.dragOverWorkKey === targetKey) {
      state.dragOverWorkKey = "";
    }
  }

  function handleWorkDragOver(event: DragEvent, target: DraftWorkItem) {
    const targetKey = String(target.key || "");
    if (!state.dragWorkKey || !targetKey || state.dragWorkKey === targetKey) return;
    event.preventDefault();
    state.dragOverWorkKey = targetKey;
    if (event.dataTransfer) event.dataTransfer.dropEffect = "move";
  }

  function handleWorkDrop(event: DragEvent, target: DraftWorkItem) {
    event.preventDefault();
    const sourceKey = String(getWorkDragPayload(event).key || state.dragWorkKey || "");
    const targetKey = String(target.key || "");
    clearDragState();
    if (!sourceKey || !targetKey || sourceKey === targetKey) return;

    const sourceWork = allWorkItems.value.find((item) => String(item.key || "") === sourceKey);
    if (!sourceWork) return;
    if (state.sortBy === "custom") {
      reorderWork(sourceKey, targetKey);
      return;
    }
    state.folderComposer = {
      open: true,
      mode: "group",
      name: defaultGroupFolderName(target, sourceWork),
      pendingWorkKeys: [sourceKey, targetKey],
    };
  }

  function closeDeleteConfirm() {
    if (deleteBusy.value) return;
    state.deleteConfirm.open = false;
    state.deleteConfirm.mode = "";
    state.deleteConfirm.item = null;
  }

  function removeDraft(item: DraftWorkItem) {
    state.deleteConfirm.mode = "single";
    state.deleteConfirm.item = item;
    state.deleteConfirm.open = true;
  }

  async function createConfirmedDeleteCommand(
    commandType: string,
    idempotencyPrefix: string,
    requestPayload: Record<string, unknown>,
    metaPayload: Record<string, unknown> = {}
  ): Promise<PlatformId> {
    const commandContext = resolveCommandContext(state.payload?.session);
    if (!commandContext) {
      throw new Error("缺少工作空间上下文，无法确认删除操作");
    }
    const command = await createCommand({
      ...commandContext,
      commandType,
      commandSource: "web",
      idempotencyKey: buildCommandIdempotencyKey(idempotencyPrefix),
      riskLevel: "high",
      requiresConfirmation: true,
      requestJson: commandJson(requestPayload),
      policySnapshotJson: commandJson({ confirmation: "dashboardDeleteModal" }),
      metaJson: commandJson({
        commandEntry: "content.library.drafts",
        ...metaPayload,
      }),
    });
    const executableCommand = await confirmCommandForExecution(commandContext, command, {
      decisionSource: "dashboardDeleteModal",
      ...requestPayload,
    });
    return executableCommand.commandId;
  }

  async function executeRemoveDraft(item: DraftWorkItem) {
    if (isStickerDraft(item)) {
      state.deletingId = notifyMessage(item.key, "");
      try {
        await createConfirmedDeleteCommand(
          "content.delete_sticker_draft",
          "sticker-draft-delete",
          {
            draftId: item.id,
          },
          {
            contentKind: "stickerPost",
          }
        );
        deleteStickerDraft(item.id);
        state.stickerDrafts = asStickerDrafts(listStickerDrafts());
        notify.success?.("公众号贴图草稿已删除");
      } finally {
        state.deletingId = null;
      }
      return;
    }

    state.deletingId = notifyMessage(item.key, "");
    try {
      const commandId = await createConfirmedDeleteCommand(
        "content.delete_draft",
        "article-draft-delete",
        {
          articleId: item.id,
        },
        {
          contentKind: "article",
        }
      );
      const result = await deleteArticleDraft(String(item.id), { commandId });
      state.payload = result;
      notify.success?.(notifyMessage(result.message, "草稿已删除"));
    } catch (error) {
      notify.error?.(getErrorMessage(error, "删除草稿失败"));
    } finally {
      state.deletingId = null;
    }
  }

  function removeAllDrafts() {
    const count = currentWorksCount.value;
    if (!count) return;
    state.deleteConfirm.mode = "all";
    state.deleteConfirm.item = null;
    state.deleteConfirm.open = true;
  }

  async function executeRemoveAllDrafts() {
    const count = currentWorksCount.value;
    if (!count) return;
    state.deletingAll = true;
    try {
      let result: DraftsPayload | null = null;
      if (activeWorksKind.value === "article") {
        const commandId = await createConfirmedDeleteCommand(
          "content.delete_all_drafts",
          "article-drafts-delete-all",
          {
            contentKind: "article",
            count,
          },
          {
            contentKind: "article",
            batch: true,
          }
        );
        result = await deleteAllArticleDrafts({ commandId });
        state.payload = result;
        notify.success?.(notifyMessage(result?.message, "公众号文章草稿已清空"));
      } else {
        await createConfirmedDeleteCommand(
          "content.delete_all_sticker_drafts",
          "sticker-drafts-delete-all",
          {
            contentKind: "stickerPost",
            count,
          },
          {
            contentKind: "stickerPost",
            batch: true,
          }
        );
        for (const item of stickerDraftItems.value) {
          deleteStickerDraft(item.id);
        }
        state.stickerDrafts = asStickerDrafts(listStickerDrafts());
        notify.success?.("公众号贴图草稿已清空");
      }
      await refreshShellSession();
    } catch (error) {
      notify.error?.(getErrorMessage(error, "一键删除草稿失败"));
    } finally {
      state.deletingAll = false;
    }
  }

  async function confirmDelete() {
    const mode = state.deleteConfirm.mode;
    const item = state.deleteConfirm.item;
    if (mode === "all") {
      await executeRemoveAllDrafts();
    } else if (item) {
      await executeRemoveDraft(item as DraftWorkItem);
    }
    state.deleteConfirm.open = false;
    state.deleteConfirm.mode = "";
    state.deleteConfirm.item = null;
  }

  onMounted(load);

  return {
    activeFolderPath,
    activeWorksKindLabel,
    activeWorksKind,
    articleWorkSummary,
    articleWorkTags,
    closePublishTargetPicker,
    closeDeleteConfirm,
    confirmPublishTarget,
    confirmDelete,
    currentWorks,
    currentWorksCount,
    activeFolder,
    closeFolder,
    closeFolderComposer,
    confirmFolderComposer,
    createFolder,
    createWork,
    deleteBusy,
    deleteConfirmDescription,
    deleteConfirmMeta,
    deleteConfirmTitle,
    formatWorkTime,
    handleFolderDragEnter,
    handleFolderDragEnd,
    handleFolderDragLeave,
    handleFolderDragOver,
    handleFolderDragStart,
    handleFolderDrop,
    handleWorkDragEnter,
    handleWorkDragEnd,
    handleWorkDragLeave,
    handleWorkDragOver,
    handleWorkDragStart,
    handleWorkDrop,
    openFolder,
    openDraft,
    openPublishAccountSettings,
    publishWork,
    reviewLegacyWork,
    deleteFolder,
    renameFolder,
    toggleFolderPinned,
    toggleFavoriteWork,
    moveWorkToFolder,
    removeAllDrafts,
    removeDraft,
    state,
    totalDraftCount,
    updateFolderComposerName,
    updatePublishTargetAccount,
    updatePublishTargetCreationType,
    updatePublishTargetPlatform,
    updateSearchText,
    updateWorksSocialContentType,
    updateWorksSocialPlatform,
    updateWorksSortBy,
    updateWorksSortDirection,
    updateWorksViewMode,
    updateWorksCategory,
    worksCategoryTabs,
    worksKindTabs,
    worksLibraryEmptyDescription,
    worksLibraryEntries,
  };
}
