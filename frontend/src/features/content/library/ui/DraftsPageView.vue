<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from "vue";
import {
  ArrowDownUp,
  ArrowLeft,
  Check,
  FileText,
  Folder,
  FolderInput,
  FolderOutput,
  FolderPlus,
  Image,
  LayoutGrid,
  List,
  ListFilter,
  Music,
  Pencil,
  Pin,
  PinOff,
  RefreshCw,
  Search,
  Send,
  Star,
  Trash2,
  UserRound,
  Video,
} from "lucide-vue-next";

import { normalizePlatformKey, PlatformLogo, platformEntries } from "@/entities/platform";
import type { PlatformEntry } from "@/entities/platform";
import { buildPublicAssetUrl } from "@/shared/config";
import {
  AppAlert,
  AppButton,
  AppCard,
  AppConfirmModal,
  AppDropdown,
  AppEmpty,
  AppInput,
  AppMenu,
  AppMenuItem,
  AppModal,
  AppTooltip,
} from "@/shared/ui";
import {
  isSocialWork,
  isStickerWork,
  resolveWorkCardTypeLabel,
  resolveWorkPlatformEntry,
  resolveWorkPreviewType,
  socialCreationOptionsForPlatform,
  socialWorkCreationTypeOptions,
} from "../config/work-type.dictionary";
import type { DraftPublishAccountItem, DraftWorkItem, DraftsState } from "../model/state";
import type {
  WorksCategoryKey,
  WorksCategoryTab,
  WorksFolder,
  WorksLibraryEntry,
  WorksSortDirection,
  WorksSortKey,
  WorksViewMode,
} from "../types";

const props = defineProps<{
  activeFolder: WorksFolder | null;
  activeFolderPath: WorksFolder[];
  deleteBusy: boolean;
  deleteConfirmDescription: string;
  deleteConfirmMeta: string;
  deleteConfirmTitle: string;
  formatWorkTime: (value: unknown) => string;
  state: DraftsState;
  worksCategoryTabs: WorksCategoryTab[];
  worksLibraryEmptyDescription: string;
  worksLibraryEntries: WorksLibraryEntry[];
}>();

const emit = defineEmits<{
  (event: "close-folder"): void;
  (event: "close-folder-composer"): void;
  (event: "close-delete-confirm"): void;
  (event: "close-publish-target-picker"): void;
  (event: "confirm-folder-composer"): void;
  (event: "confirm-delete"): void;
  (event: "confirm-publish-target"): void;
  (event: "create-folder"): void;
  (event: "create-work"): void;
  (event: "delete-folder", folder: WorksFolder): void;
  (event: "folder-drag-enter", dragEvent: DragEvent, folder: WorksFolder): void;
  (event: "folder-drag-end"): void;
  (event: "folder-drag-leave", dragEvent: DragEvent, folder: WorksFolder): void;
  (event: "folder-drag-over", dragEvent: DragEvent, folder: WorksFolder): void;
  (event: "folder-drag-start", dragEvent: DragEvent, folder: WorksFolder): void;
  (event: "folder-drop", dragEvent: DragEvent, folder: WorksFolder): void;
  (event: "open-folder", folder: WorksFolder): void;
  (event: "open-draft", item: DraftWorkItem): void;
  (event: "open-publish-account-settings"): void;
  (event: "rename-folder", folder: WorksFolder, name: string): void;
  (event: "move-work-to-folder", item: DraftWorkItem, folderId: string | null): void;
  (event: "remove-draft", item: DraftWorkItem): void;
  (event: "publish-work", item: DraftWorkItem): void;
  (event: "review-legacy-work", item: DraftWorkItem): void;
  (event: "toggle-favorite-work", item: DraftWorkItem): void;
  (event: "toggle-folder-pinned", folder: WorksFolder): void;
  (event: "update-folder-composer-name", value: string): void;
  (event: "update-publish-target-account", value: string): void;
  (event: "update-publish-target-creation-type", value: string): void;
  (event: "update-publish-target-platform", value: string): void;
  (event: "update-search", value: string): void;
  (event: "update-sort-by", value: WorksSortKey): void;
  (event: "update-sort-direction", value: WorksSortDirection): void;
  (event: "update-view-mode", value: WorksViewMode): void;
  (event: "update-works-category", value: WorksCategoryKey): void;
  (event: "update-works-social-content-type", value: string): void;
  (event: "update-works-social-platform", value: string): void;
  (event: "work-drag-enter", dragEvent: DragEvent, item: DraftWorkItem): void;
  (event: "work-drag-end"): void;
  (event: "work-drag-leave", dragEvent: DragEvent, item: DraftWorkItem): void;
  (event: "work-drag-over", dragEvent: DragEvent, item: DraftWorkItem): void;
  (event: "work-drag-start", dragEvent: DragEvent, item: DraftWorkItem): void;
  (event: "work-drop", dragEvent: DragEvent, item: DraftWorkItem): void;
}>();

const sortOptions: Array<{ key: WorksSortKey; label: string }> = [
  { key: "updated", label: "修改时间" },
  { key: "created", label: "创建时间" },
  { key: "title", label: "标题" },
  { key: "custom", label: "自定义排序" },
];

const sortDirectionOptions: Array<{ key: WorksSortDirection; label: string }> = [
  { key: "asc", label: "正序" },
  { key: "desc", label: "倒序" },
];

const allSocialPlatformOption: PlatformEntry = {
  key: "all",
  label: "全部平台",
  mark: "全",
  tone: "other",
  description: "查看全部社交媒体作品",
};

const viewOptions: Array<{ key: WorksViewMode; label: string; icon: typeof LayoutGrid }> = [
  { key: "card", label: "卡片视图", icon: LayoutGrid },
  { key: "list", label: "列表视图", icon: List },
];

type PublishPreviewType = "article" | "image" | "video" | "music";

interface PublishCreationOption {
  key: string;
  label: string;
  previewType: PublishPreviewType;
}

const failedCoverKeys = ref(new Set<string>());
const editingFolderId = ref("");
const editingFolderName = ref("");
const folderContextMenu = ref<{
  folder: WorksFolder | null;
  open: boolean;
  x: number;
  y: number;
}>({
  folder: null,
  open: false,
  x: 0,
  y: 0,
});
const movingWork = ref<DraftWorkItem | null>(null);
const filterCategoryOptions = computed(() => props.worksCategoryTabs);
const socialPlatformOptions = computed(() => [allSocialPlatformOption, ...platformEntries]);
const folderEntries = computed(() => props.worksLibraryEntries.filter((entry) => entry.kind === "folder"));
const workEntries = computed(() => props.worksLibraryEntries.filter((entry) => entry.kind === "work"));
const showFolderSection = computed(() => props.state.activeCategory === "all");
const worksTitle = computed(() => "作品");
const worksHint = computed(() =>
  props.activeFolder
    ? "拖动作品到其他作品可创建新文件夹；点击作品进入编辑。"
    : "拖动作品到文件夹归档，拖到其他作品可创建文件夹。"
);
const folderEmptyText = computed(() => (props.state.searchText.trim() ? "没有匹配的文件夹" : "新建文件夹"));
const activeSortLabel = computed(
  () => sortOptions.find((item) => item.key === props.state.sortBy)?.label || "修改时间"
);
const activeDirectionLabel = computed(
  () => sortDirectionOptions.find((item) => item.key === props.state.sortDirection)?.label || "倒序"
);
const activeFilterLabel = computed(() => {
  if (props.state.activeCategory === "all") return "全部";
  if (props.state.activeCategory === "social") {
    if (props.state.activeSocialPlatform === "all") return `社交媒体 / ${activeSocialPlatformLabel.value}`;
    return `社交媒体 / ${activeSocialPlatformLabel.value} / ${activeSocialContentTypeLabel.value}`;
  }
  return filterCategoryOptions.value.find((item) => item.key === props.state.activeCategory)?.label || "作品";
});
const activeSocialPlatformLabel = computed(
  () => socialPlatformOptions.value.find((item) => item.key === props.state.activeSocialPlatform)?.label || "全部平台"
);
const activeSocialContentTypeLabel = computed(
  () => socialWorkCreationTypeOptions.find((item) => item.key === props.state.activeSocialContentType)?.label || "全部"
);
const activeSocialContentTypeOptions = computed(() => {
  if (props.state.activeSocialPlatform === "all") return [];
  return socialCreationOptionsForPlatform(props.state.activeSocialPlatform);
});
const ActiveViewIcon = computed(() => (props.state.viewMode === "list" ? List : LayoutGrid));
const folderComposerName = computed(() => props.state.folderComposer.name.trim());
const folderComposerTitle = computed(() =>
  props.state.folderComposer.mode === "group" ? "创建作品文件夹" : "新建文件夹"
);
const folderComposerDescription = computed(() =>
  props.state.folderComposer.mode === "group"
    ? "松开后会把这两个作品放进同一个文件夹，方便后续继续拖入其他作品。"
    : "创建一个作品文件夹，用来归档图文、贴图和后续创作资产。"
);
const movingWorkKey = computed(() => String(movingWork.value?.key || ""));
const movingWorkTitle = computed(() =>
  String(movingWork.value?.title || (isStickerWork(movingWork.value || undefined) ? "未命名贴图" : "未命名作品"))
);
const movingWorkCurrentFolderId = computed(() =>
  movingWorkKey.value ? props.state.workFolderMap[movingWorkKey.value] || "" : ""
);
const moveModalOpen = computed(() => Boolean(movingWork.value));
const moveFolderCountMap = computed(() =>
  Object.values(props.state.workFolderMap).reduce<Record<string, number>>((map, folderId) => {
    if (folderId) map[folderId] = (map[folderId] || 0) + 1;
    return map;
  }, {})
);
const publishPicker = computed(() => props.state.publishTargetPicker);
const publishCandidatePlatforms = computed(() => {
  const seen = new Set<string>();
  return publishPicker.value.candidates
    .map((candidate) => platformEntryForKey(candidate.platformKey))
    .filter((entry) => {
      if (!entry.key || seen.has(entry.key)) return false;
      seen.add(entry.key);
      return true;
    });
});
const publishCreationOptions = computed(() => {
  const platformKey = publishPicker.value.platformKey;
  const seen = new Set<string>();
  return publishPicker.value.candidates
    .filter((candidate) => candidate.platformKey === platformKey)
    .map((candidate) => String(candidate.creationType || ""))
    .filter((creationType) => {
      if (!creationType || seen.has(creationType)) return false;
      seen.add(creationType);
      return true;
    })
    .map((creationType) => publishCreationOptionForKey(creationType));
});
const publishAccountOptions = computed(() =>
  props.state.platformAccounts.filter((account) => accountPlatformKey(account) === publishPicker.value.platformKey)
);
const publishSelectedPlatform = computed(() => platformEntryForKey(publishPicker.value.platformKey));
const publishSelectedCreationLabel = computed(
  () => publishCreationOptionForKey(publishPicker.value.creationType).label || "创作类型"
);
const publishSelectedAccount = computed(
  () => publishAccountOptions.value.find((account) => accountId(account) === publishPicker.value.accountId) || null
);
const publishModalTitle = computed(() => (publishPicker.value.mode === "social" ? "选择发布账号" : "选择发布目标"));
const publishModalDescription = computed(() =>
  publishPicker.value.mode === "social"
    ? "这个作品已经指定社交平台和创作类型，只需要选择发布账号。"
    : "先选择匹配的平台和创作类型，再选择账号发布。"
);
const publishTargetSummary = computed(
  () =>
    `${publishSelectedPlatform.value.label}/${publishSelectedCreationLabel.value}${
      publishSelectedAccount.value ? ` · ${accountName(publishSelectedAccount.value)}` : ""
    }`
);
const publishConfirmDisabled = computed(
  () =>
    props.state.publishTargetSubmitting ||
    props.state.platformAccountsLoading ||
    !publishPicker.value.platformKey ||
    !publishPicker.value.creationType ||
    !publishPicker.value.accountId
);

function updateDeleteConfirmOpen(open: boolean) {
  if (!open) emit("close-delete-confirm");
}

function updatePublishTargetOpen(open: boolean) {
  if (!open) emit("close-publish-target-picker");
}

function submitFolderComposer() {
  if (folderComposerName.value) emit("confirm-folder-composer");
}

function closeMoveModal() {
  movingWork.value = null;
}

function updateMoveModalOpen(open: boolean) {
  if (!open) closeMoveModal();
}

function openMoveModal(item: DraftWorkItem) {
  movingWork.value = item;
}

function closeFolderContextMenu() {
  folderContextMenu.value = {
    folder: null,
    open: false,
    x: 0,
    y: 0,
  };
}

function openFolderContextMenu(event: MouseEvent, folder: WorksFolder) {
  const menuWidth = 154;
  const menuHeight = 116;
  const x = Math.max(8, Math.min(event.clientX, window.innerWidth - menuWidth - 8));
  const y = Math.max(8, Math.min(event.clientY, window.innerHeight - menuHeight - 8));
  folderContextMenu.value = {
    folder,
    open: true,
    x,
    y,
  };
}

function startRenameFolder(folder: WorksFolder) {
  editingFolderId.value = folder.id;
  editingFolderName.value = folder.name;
  closeFolderContextMenu();
  nextTick(() => {
    const input = document.querySelector<HTMLInputElement>(".works-folder-card-input");
    input?.focus();
    input?.select();
  });
}

function cancelRenameFolder() {
  editingFolderId.value = "";
  editingFolderName.value = "";
}

function submitRenameFolder(folder: WorksFolder) {
  const nextName = editingFolderName.value.trim();
  if (nextName) emit("rename-folder", folder, nextName);
  cancelRenameFolder();
}

function handleFolderContextAction(action: "delete" | "pin" | "rename") {
  const folder = folderContextMenu.value.folder;
  if (!folder) return;
  if (action === "rename") {
    startRenameFolder(folder);
    return;
  }
  closeFolderContextMenu();
  if (action === "pin") emit("toggle-folder-pinned", folder);
  if (action === "delete") emit("delete-folder", folder);
}

function isCurrentMoveTarget(folderId: string | null) {
  return movingWorkCurrentFolderId.value === String(folderId || "");
}

function moveWorkToFolder(folderId: string | null) {
  const item = movingWork.value;
  if (!item || isCurrentMoveTarget(folderId)) return;
  closeMoveModal();
  emit("move-work-to-folder", item, folderId);
}

function platformEntryForKey(platformKey: string): PlatformEntry {
  const normalizedKey = normalizePlatformKey(platformKey);
  return platformEntries.find((entry) => entry.key === normalizedKey) || resolveWorkPlatformEntry(undefined);
}

function publishCreationOptionForKey(creationType: string): PublishCreationOption {
  const key = String(creationType || "");
  const dictionaryOption = socialWorkCreationTypeOptions.find((item) => item.key === key);
  if (dictionaryOption) {
    return {
      key: dictionaryOption.key,
      label: dictionaryOption.label,
      previewType: dictionaryOption.previewType,
    };
  }
  return {
    key,
    label: key || "创作类型",
    previewType: "article",
  };
}

function accountId(account: DraftPublishAccountItem | undefined) {
  return String(account?.id || "");
}

function accountPlatformKey(account: DraftPublishAccountItem | undefined) {
  return normalizePlatformKey(account?.platformKey || account?.["platform"] || account?.["platformCode"] || "");
}

function accountName(account: DraftPublishAccountItem | null | undefined) {
  return String(account?.name || account?.["accountName"] || "未命名账号");
}

function isPublishPlatformActive(platformKey: string) {
  return publishPicker.value.platformKey === platformKey;
}

function isPublishCreationActive(creationType: string) {
  return publishPicker.value.creationType === creationType;
}

function isPublishAccountActive(account: DraftPublishAccountItem) {
  return accountId(account) === publishPicker.value.accountId;
}

function workStatusText(item: DraftWorkItem | undefined, fallback = "") {
  return String(item?.statusLabel || item?.status || fallback || "").toLowerCase();
}

function workStatusTone(entry: WorksLibraryEntry) {
  const status = workStatusText(entry.item, entry.statusLabel);
  if (status.includes("失败") || status.includes("failed") || status.includes("error")) return "is-failed";
  if (status.includes("已发布") || status.includes("published")) return "is-published";
  if (
    status.includes("发布中") ||
    status.includes("生成中") ||
    status.includes("执行中") ||
    status.includes("publishing") ||
    status.includes("generating") ||
    status.includes("running")
  ) {
    return "is-running";
  }
  if (
    status.includes("待发布") ||
    status.includes("待发送") ||
    status.includes("ready") ||
    status.includes("pending")
  ) {
    return "is-ready";
  }
  return "is-draft";
}

function workTypeIcon(item: DraftWorkItem | undefined) {
  const type = resolveWorkPreviewType(item);
  if (type === "video") return Video;
  if (type === "music") return Music;
  if (type === "image") return Image;
  return FileText;
}

function workPreviewKind(item: DraftWorkItem | undefined) {
  const previewType = resolveWorkPreviewType(item);
  if (previewType === "video") return "is-preview-video";
  if (previewType === "music") return "is-preview-audio";
  if (previewType === "image") return "is-preview-image";
  return "is-preview-article";
}

function workCoverPresetUrl(item: DraftWorkItem | undefined) {
  if (!item) return "";
  const previewType = resolveWorkPreviewType(item);
  const file = previewType === "music" ? "audio" : previewType === "article" ? "text" : previewType;
  return buildPublicAssetUrl(`assets/images/work-cover-presets/${file}.png`);
}

function workCoverSource(entry: WorksLibraryEntry) {
  if (entry.item?.coverUrl && !failedCoverKeys.value.has(entry.key)) {
    return entry.item.coverUrl;
  }
  return workCoverPresetUrl(entry.item);
}

function workCoverPlaceholderLabel(entry: WorksLibraryEntry) {
  if (!entry.item) return "";
  if (entry.item.coverUrl && failedCoverKeys.value.has(entry.key)) return "封面加载失败";
  return entry.item.coverUrl ? "" : "封面未设置";
}

function workTypeBadgeLabel(item: DraftWorkItem | undefined) {
  if (!item) return "作品";
  return resolveWorkCardTypeLabel(item);
}

function isFavoriteWork(item: DraftWorkItem | undefined) {
  return Boolean(item?.key && props.state.favoriteWorkKeys.includes(String(item.key)));
}

function canPublishWork(item: DraftWorkItem | undefined) {
  if (!item) return false;
  const status = workStatusText(item);
  if (
    status.includes("已发布") ||
    status.includes("发布中") ||
    status.includes("已删除") ||
    status.includes("删除中") ||
    status.includes("生成中") ||
    status.includes("执行中") ||
    status.includes("published") ||
    status.includes("publishing") ||
    status.includes("deleted") ||
    status.includes("deleting") ||
    status.includes("generating") ||
    status.includes("running")
  ) {
    return false;
  }
  if (isStickerWork(item)) {
    return status.includes("待发布") || status.includes("ready");
  }
  return true;
}

function workPublishTooltip(item: DraftWorkItem | undefined) {
  return isStickerWork(item) ? "打开贴图发布" : "发布作品";
}

function openEntry(entry: WorksLibraryEntry) {
  if (entry.kind === "folder" && entry.folder) {
    emit("open-folder", entry.folder);
    return;
  }
  if (entry.item) emit("open-draft", entry.item);
}

function markCoverFailed(entry: WorksLibraryEntry) {
  failedCoverKeys.value = new Set([...failedCoverKeys.value, entry.key]);
}

function handleWorkCardDragStart(event: DragEvent, item: DraftWorkItem) {
  const dragSource = event.currentTarget;
  if (event.dataTransfer && dragSource instanceof HTMLElement) {
    const rect = dragSource.getBoundingClientRect();
    const offsetX = Math.min(Math.max(event.clientX - rect.left, 0), rect.width);
    const offsetY = Math.min(Math.max(event.clientY - rect.top, 0), rect.height);
    event.dataTransfer.setDragImage(dragSource, offsetX, offsetY);
  }
  emit("work-drag-start", event, item);
}

onMounted(() => {
  document.addEventListener("click", closeFolderContextMenu);
});

onBeforeUnmount(() => {
  document.removeEventListener("click", closeFolderContextMenu);
});
</script>

<template>
  <div class="list-page-vue">
    <AppAlert v-if="state.error" type="error" show-icon :message="state.error" />

    <section class="works-panel-vue" :aria-busy="state.loading">
      <header class="works-library-toolbar">
        <div class="works-title-block">
          <h2>作品</h2>
          <p>通过创作类型、平台和文件夹进行组合管理。</p>
        </div>

        <div class="works-library-actions">
          <label class="works-search-control studio-workspace-search" aria-label="搜索作品">
            <Search aria-hidden="true" />
            <AppInput
              :value="state.searchText"
              aria-label="搜索作品"
              placeholder="搜索作品、平台、标签"
              @update:value="emit('update-search', $event)"
            />
          </label>

          <div class="works-tool-actions" aria-label="作品工具">
            <AppDropdown
              placement="bottom-right"
              :overlay-class-name="
                [
                  'works-filter-popover',
                  state.activeCategory === 'social' ? 'is-social-filter' : 'is-category-filter',
                ].join(' ')
              "
            >
              <AppTooltip title="筛选作品" placement="top">
                <AppButton
                  class="works-icon-button"
                  size="icon"
                  type="text"
                  :class="{ active: state.activeCategory !== 'all' }"
                  aria-label="筛选作品"
                >
                  <ListFilter />
                </AppButton>
              </AppTooltip>
              <template #overlay>
                <div class="works-popover-head">
                  <strong>筛选作品</strong>
                  <span>{{ activeFilterLabel }}</span>
                </div>
                <div class="works-filter-cascade" :class="{ 'is-social-filter': state.activeCategory === 'social' }">
                  <section class="works-filter-column" aria-label="作品分类">
                    <div class="works-popover-subhead">
                      <strong>分类</strong>
                    </div>
                    <AppMenu class="works-tool-menu" aria-label="筛选作品">
                      <AppMenuItem
                        v-for="item in filterCategoryOptions"
                        :key="item.key"
                        class="works-tool-menu-item"
                        :active="state.activeCategory === item.key"
                        @click="emit('update-works-category', item.key)"
                      >
                        <Check class="works-menu-check" />
                        <span>{{ item.label }}</span>
                        <small>{{ item.count }}</small>
                      </AppMenuItem>
                    </AppMenu>
                  </section>

                  <section
                    v-if="state.activeCategory === 'social'"
                    class="works-filter-column"
                    aria-label="社交媒体平台"
                  >
                    <div class="works-popover-subhead">
                      <strong>平台</strong>
                      <span>{{ activeSocialPlatformLabel }}</span>
                    </div>
                    <AppMenu class="works-tool-menu works-platform-menu" aria-label="社交媒体平台">
                      <AppMenuItem
                        v-for="item in socialPlatformOptions"
                        :key="item.key"
                        class="works-tool-menu-item works-platform-menu-item"
                        :active="state.activeSocialPlatform === item.key"
                        @click="emit('update-works-social-platform', item.key)"
                      >
                        <Check class="works-menu-check" />
                        <span class="works-platform-option">
                          <span v-if="item.key === 'all'" class="works-platform-all-logo">全</span>
                          <PlatformLogo v-else :entry="item" size="small" />
                          <span>{{ item.label }}</span>
                        </span>
                      </AppMenuItem>
                    </AppMenu>
                  </section>

                  <section
                    v-if="state.activeCategory === 'social'"
                    class="works-filter-column"
                    aria-label="平台创作类型"
                  >
                    <div class="works-popover-subhead">
                      <strong>创作类型</strong>
                      <span v-if="state.activeSocialPlatform !== 'all'">{{ activeSocialContentTypeLabel }}</span>
                    </div>
                    <AppMenu
                      v-if="state.activeSocialPlatform !== 'all'"
                      class="works-tool-menu works-social-type-menu"
                      aria-label="平台创作类型"
                    >
                      <AppMenuItem
                        v-for="item in activeSocialContentTypeOptions"
                        :key="item.key"
                        class="works-tool-menu-item"
                        :active="state.activeSocialContentType === item.key"
                        @click="emit('update-works-social-content-type', item.key)"
                      >
                        <Check class="works-menu-check" />
                        <span>{{ item.label }}</span>
                      </AppMenuItem>
                    </AppMenu>
                    <p v-else class="works-filter-column-empty">选择具体平台后显示支持的创作类型</p>
                  </section>
                </div>
              </template>
            </AppDropdown>

            <AppDropdown placement="bottom-right" overlay-class-name="works-sort-popover">
              <AppTooltip :title="`排序：${activeSortLabel} / ${activeDirectionLabel}`" placement="top">
                <AppButton
                  class="works-icon-button"
                  size="icon"
                  type="text"
                  :class="{ active: state.sortBy !== 'updated' || state.sortDirection !== 'desc' }"
                  aria-label="排序作品"
                >
                  <ArrowDownUp />
                </AppButton>
              </AppTooltip>
              <template #overlay>
                <AppMenu class="works-tool-menu" aria-label="排序字段">
                  <AppMenuItem
                    v-for="item in sortOptions"
                    :key="item.key"
                    class="works-tool-menu-item"
                    :active="state.sortBy === item.key"
                    @click="emit('update-sort-by', item.key)"
                  >
                    <Check class="works-menu-check" />
                    <span>{{ item.label }}</span>
                  </AppMenuItem>
                </AppMenu>
                <div class="works-menu-divider"></div>
                <AppMenu class="works-tool-menu" aria-label="排序方向">
                  <AppMenuItem
                    v-for="item in sortDirectionOptions"
                    :key="item.key"
                    class="works-tool-menu-item"
                    :active="state.sortDirection === item.key"
                    @click="emit('update-sort-direction', item.key)"
                  >
                    <Check class="works-menu-check" />
                    <span>{{ item.label }}</span>
                  </AppMenuItem>
                </AppMenu>
              </template>
            </AppDropdown>

            <AppDropdown placement="bottom-right" overlay-class-name="works-view-popover">
              <AppTooltip title="切换视图" placement="top">
                <AppButton
                  class="works-icon-button"
                  size="icon"
                  type="text"
                  :class="{ active: state.viewMode !== 'card' }"
                  aria-label="切换作品视图"
                >
                  <component :is="ActiveViewIcon" />
                </AppButton>
              </AppTooltip>
              <template #overlay>
                <AppMenu class="works-tool-menu" aria-label="切换作品视图">
                  <AppMenuItem
                    v-for="item in viewOptions"
                    :key="item.key"
                    class="works-tool-menu-item"
                    :active="state.viewMode === item.key"
                    @click="emit('update-view-mode', item.key)"
                  >
                    <Check class="works-menu-check" />
                    <component :is="item.icon" class="works-menu-leading-icon" />
                    <span>{{ item.label }}</span>
                  </AppMenuItem>
                </AppMenu>
              </template>
            </AppDropdown>
          </div>

          <AppButton type="primary" @click="emit('create-work')">新建作品</AppButton>
        </div>
      </header>

      <div v-if="activeFolder" class="works-folder-bar">
        <button type="button" class="works-folder-back" aria-label="返回作品根目录" @click="emit('close-folder')">
          <ArrowLeft />
        </button>
        <nav class="works-folder-breadcrumb" aria-label="文件夹路径">
          <button type="button" @click="emit('close-folder')">作品根目录</button>
          <template v-for="folder in activeFolderPath" :key="folder.id">
            <span aria-hidden="true">/</span>
            <button
              type="button"
              :class="{ current: folder.id === activeFolder.id }"
              @click="emit('open-folder', folder)"
            >
              {{ folder.name }}
            </button>
          </template>
        </nav>
      </div>

      <section v-if="showFolderSection" class="works-library-section works-folder-section" aria-label="文件夹">
        <div class="works-section-head">
          <div>
            <strong
              >文件夹<em>{{ folderEntries.length }}</em></strong
            >
            <span>把作品拖入文件夹即可归档。</span>
          </div>
        </div>

        <div v-if="folderEntries.length" class="works-folder-grid">
          <article
            v-for="entry in folderEntries"
            :key="entry.key"
            class="works-folder-card"
            :class="{
              'is-drag-over': entry.folder && state.dragOverFolderId === entry.folder.id,
              'is-sort-target': entry.folder && state.dragOverFolderSortId === entry.folder.id,
              'is-sort-before':
                entry.folder &&
                state.dragOverFolderSortId === entry.folder.id &&
                state.dragOverFolderPosition === 'before',
              'is-sort-after':
                entry.folder &&
                state.dragOverFolderSortId === entry.folder.id &&
                state.dragOverFolderPosition === 'after',
              'is-dragging': entry.folder && state.dragFolderId === entry.folder.id,
              'is-pinned': Boolean(entry.folder?.pinned),
            }"
            draggable="true"
            role="button"
            tabindex="0"
            @click="openEntry(entry)"
            @contextmenu.prevent.stop="entry.folder && openFolderContextMenu($event, entry.folder)"
            @dragstart="entry.folder && emit('folder-drag-start', $event, entry.folder)"
            @dragend="emit('folder-drag-end')"
            @dragenter="entry.folder && emit('folder-drag-enter', $event, entry.folder)"
            @dragleave="entry.folder && emit('folder-drag-leave', $event, entry.folder)"
            @dragover="entry.folder && emit('folder-drag-over', $event, entry.folder)"
            @drop="entry.folder && emit('folder-drop', $event, entry.folder)"
            @keydown.enter.prevent="openEntry(entry)"
            @keydown.space.prevent="openEntry(entry)"
          >
            <span class="works-folder-icon"><Folder /></span>
            <span class="works-folder-copy">
              <input
                v-if="entry.folder && editingFolderId === entry.folder.id"
                v-model="editingFolderName"
                class="works-folder-card-input"
                aria-label="编辑文件夹名称"
                autofocus
                @click.stop
                @blur="submitRenameFolder(entry.folder)"
                @keydown.enter.prevent.stop="submitRenameFolder(entry.folder)"
                @keydown.esc.prevent.stop="cancelRenameFolder"
                @keydown.space.stop
              />
              <strong v-else>{{ entry.title }}</strong>
              <small>{{ entry.summary }}</small>
            </span>
          </article>
          <button class="works-folder-add-card" type="button" @click="emit('create-folder')">
            <span class="works-folder-add-icon"><FolderPlus /></span>
            <span class="works-folder-copy">
              <strong>新建文件夹</strong>
              <small>继续整理作品</small>
            </span>
          </button>
        </div>

        <div v-else-if="!state.loading" class="works-folder-grid works-folder-grid--empty">
          <button class="works-folder-add-card works-folder-empty" type="button" @click="emit('create-folder')">
            <span class="works-folder-add-icon"><FolderPlus /></span>
            <span class="works-folder-copy">
              <strong>{{ folderEmptyText }}</strong>
            </span>
          </button>
        </div>
      </section>

      <div
        v-if="folderContextMenu.open"
        class="works-folder-context-menu"
        :style="{ left: `${folderContextMenu.x}px`, top: `${folderContextMenu.y}px` }"
        role="menu"
        @click.stop
      >
        <button type="button" role="menuitem" @click="handleFolderContextAction('rename')">
          <Pencil />
          <span>重命名</span>
        </button>
        <button type="button" role="menuitem" @click="handleFolderContextAction('pin')">
          <component :is="folderContextMenu.folder?.pinned ? PinOff : Pin" />
          <span>{{ folderContextMenu.folder?.pinned ? "取消置顶" : "置顶" }}</span>
        </button>
        <button type="button" role="menuitem" class="danger" @click="handleFolderContextAction('delete')">
          <Trash2 />
          <span>删除</span>
        </button>
      </div>

      <section class="works-library-section" aria-label="作品">
        <div class="works-section-head">
          <div>
            <strong
              >{{ worksTitle }}<em>{{ workEntries.length }}</em></strong
            >
            <span>{{ worksHint }}</span>
          </div>
        </div>

        <div
          v-if="workEntries.length"
          class="works-library-grid"
          :class="{ 'is-list-view': state.viewMode === 'list' }"
        >
          <article
            v-for="entry in workEntries"
            :key="entry.key"
            class="works-library-card"
            :class="{
              'is-dragging': entry.item && state.dragWorkKey === entry.item.key,
              'is-favorite': isFavoriteWork(entry.item),
              'is-work-drop-target': entry.item && state.dragOverWorkKey === entry.item.key,
            }"
            :data-drop-label="state.sortBy === 'custom' ? '松开调整排序' : '松开创建文件夹'"
            draggable="true"
            role="button"
            tabindex="0"
            @click="openEntry(entry)"
            @dragstart="entry.item && handleWorkCardDragStart($event, entry.item)"
            @dragend="emit('work-drag-end')"
            @dragenter.stop="entry.item && emit('work-drag-enter', $event, entry.item)"
            @dragleave.stop="entry.item && emit('work-drag-leave', $event, entry.item)"
            @dragover.stop="entry.item && emit('work-drag-over', $event, entry.item)"
            @drop.stop="entry.item && emit('work-drop', $event, entry.item)"
            @keydown.enter.prevent="openEntry(entry)"
            @keydown.space.prevent="openEntry(entry)"
          >
            <div
              class="works-library-cover"
              :class="[
                workPreviewKind(entry.item),
                {
                  empty: !workCoverSource(entry),
                  'is-placeholder-cover': workCoverPlaceholderLabel(entry),
                },
              ]"
            >
              <img
                v-if="workCoverSource(entry)"
                :src="workCoverSource(entry)"
                :alt="entry.title"
                draggable="false"
                loading="lazy"
                @error="entry.item?.coverUrl && !failedCoverKeys.has(entry.key) && markCoverFailed(entry)"
              />
              <component :is="workTypeIcon(entry.item)" v-else />
              <span v-if="workCoverPlaceholderLabel(entry)" class="works-library-cover-placeholder">
                {{ workCoverPlaceholderLabel(entry) }}
              </span>
              <div v-if="entry.item" class="works-library-cover-bar">
                <span
                  class="works-library-type-badge"
                  :class="{
                    'is-social-type': isSocialWork(entry.item),
                    'is-plain-type': !isSocialWork(entry.item),
                  }"
                  :title="workTypeBadgeLabel(entry.item)"
                >
                  <PlatformLogo
                    v-if="isSocialWork(entry.item)"
                    :entry="resolveWorkPlatformEntry(entry.item)"
                    size="small"
                  />
                  <component v-else :is="workTypeIcon(entry.item)" class="works-library-type-icon" />
                  <span>{{ workTypeBadgeLabel(entry.item) }}</span>
                </span>
                <span class="works-library-status-badge" :class="workStatusTone(entry)" :title="entry.statusLabel">
                  {{ entry.statusLabel }}
                </span>
              </div>
            </div>

            <div class="works-library-card-body">
              <div class="works-library-title-row">
                <strong :title="entry.title">{{ entry.title }}</strong>
                <Star v-if="isFavoriteWork(entry.item)" class="works-library-favorite-mark" aria-hidden="true" />
              </div>
              <div class="works-library-card-meta">
                <time v-if="entry.updatedAt" :datetime="entry.updatedAt">{{ formatWorkTime(entry.updatedAt) }}</time>
              </div>
            </div>

            <div v-if="entry.item" class="works-library-card-actions">
              <AppTooltip title="移动作品" placement="top">
                <button
                  class="studio-action-icon studio-action-icon--neutral"
                  type="button"
                  :disabled="state.deletingId === entry.item.key"
                  aria-label="移动作品"
                  @click.stop="openMoveModal(entry.item)"
                >
                  <FolderInput />
                </button>
              </AppTooltip>
              <AppTooltip :title="isFavoriteWork(entry.item) ? '取消收藏' : '收藏作品'" placement="top">
                <button
                  class="studio-action-icon"
                  :class="
                    isFavoriteWork(entry.item) ? 'studio-action-icon--create is-active' : 'studio-action-icon--neutral'
                  "
                  type="button"
                  :aria-label="isFavoriteWork(entry.item) ? '取消收藏' : '收藏作品'"
                  :aria-pressed="isFavoriteWork(entry.item)"
                  :disabled="state.deletingId === entry.item.key"
                  @click.stop="emit('toggle-favorite-work', entry.item)"
                >
                  <Star />
                </button>
              </AppTooltip>
              <AppTooltip title="删除作品" placement="top">
                <button
                  class="studio-action-icon studio-action-icon--danger"
                  type="button"
                  :disabled="state.deletingId === entry.item.key"
                  aria-label="删除作品"
                  @click.stop="emit('remove-draft', entry.item)"
                >
                  <Trash2 />
                </button>
              </AppTooltip>
              <AppTooltip v-if="entry.item['contentItemId'] || entry.item.stickerDraftId" title="审阅并转入统一创作" placement="top">
                <button class="studio-action-icon studio-action-icon--neutral" type="button"
                  :disabled="state.deletingId === entry.item.key" aria-label="审阅并转入统一创作"
                  @click.stop="emit('review-legacy-work', entry.item)">
                  <RefreshCw />
                </button>
              </AppTooltip>
              <AppTooltip v-if="canPublishWork(entry.item)" :title="workPublishTooltip(entry.item)" placement="top">
                <button
                  class="studio-action-icon studio-action-icon--create"
                  type="button"
                  :disabled="state.deletingId === entry.item.key"
                  aria-label="发布作品"
                  @click.stop="emit('publish-work', entry.item)"
                >
                  <Send />
                </button>
              </AppTooltip>
            </div>
          </article>
        </div>

        <AppEmpty v-else-if="!state.loading" :description="worksLibraryEmptyDescription" />
      </section>
    </section>

    <AppModal
      :open="state.folderComposer.open"
      :description="folderComposerDescription"
      :mask-closable="false"
      size="sm"
      :title="folderComposerTitle"
      body-class="works-folder-modal-body"
      @cancel="emit('close-folder-composer')"
    >
      <label class="works-folder-name-field">
        <span>文件夹名称</span>
        <AppInput
          :value="state.folderComposer.name"
          aria-label="文件夹名称"
          autofocus
          placeholder="输入文件夹名称"
          @keydown.enter.prevent="submitFolderComposer"
          @update:value="emit('update-folder-composer-name', $event)"
        />
      </label>
      <p class="works-folder-modal-hint">
        {{ state.folderComposer.mode === "group" ? "确认后会自动进入这个文件夹。" : "创建后可以把作品拖进文件夹。" }}
      </p>
      <template #footer>
        <AppButton @click="emit('close-folder-composer')">取消</AppButton>
        <AppButton type="primary" :disabled="!folderComposerName" @click="submitFolderComposer">创建</AppButton>
      </template>
    </AppModal>

    <AppModal
      :open="moveModalOpen"
      description="选择目标位置，作品会从当前文件夹移动到新的位置。"
      size="md"
      title="移动作品"
      body-class="works-move-modal-body"
      @cancel="closeMoveModal"
      @update:open="updateMoveModalOpen"
    >
      <div class="works-move-work">
        <span><FileText /></span>
        <strong :title="movingWorkTitle">{{ movingWorkTitle }}</strong>
      </div>

      <div class="works-move-target-list" aria-label="移动目标">
        <button
          class="works-move-target"
          type="button"
          :disabled="isCurrentMoveTarget(null)"
          @click="moveWorkToFolder(null)"
        >
          <span class="works-move-target-icon"><FolderOutput /></span>
          <span class="works-move-target-copy">
            <strong>作品根目录</strong>
            <small>{{ isCurrentMoveTarget(null) ? "当前位置" : "移出文件夹，回到根目录" }}</small>
          </span>
          <em v-if="isCurrentMoveTarget(null)">当前</em>
        </button>

        <button
          v-for="folder in state.folders"
          :key="folder.id"
          class="works-move-target"
          type="button"
          :disabled="isCurrentMoveTarget(folder.id)"
          @click="moveWorkToFolder(folder.id)"
        >
          <span class="works-move-target-icon"><Folder /></span>
          <span class="works-move-target-copy">
            <strong>{{ folder.name }}</strong>
            <small>{{ moveFolderCountMap[folder.id] || 0 }} 个作品</small>
          </span>
          <em v-if="isCurrentMoveTarget(folder.id)">当前</em>
        </button>
      </div>

      <template #footer>
        <AppButton @click="closeMoveModal">取消</AppButton>
      </template>
    </AppModal>

    <AppModal
      :open="state.publishTargetPicker.open"
      :description="publishModalDescription"
      :mask-closable="!state.publishTargetSubmitting"
      :width="'min(1180px, calc(100vw - 48px))'"
      :title="publishModalTitle"
      body-class="works-publish-modal-body"
      class="works-publish-modal"
      @cancel="emit('close-publish-target-picker')"
      @update:open="updatePublishTargetOpen"
    >
      <div class="works-publish-flow" :class="{ 'is-social-target': state.publishTargetPicker.mode === 'social' }">
        <AppCard :padded="false" class="works-publish-overview" aria-label="发布摘要">
          <div class="works-publish-work">
            <span class="works-publish-work-icon"><Send /></span>
            <span class="works-publish-work-copy">
              <small>发布作品</small>
              <strong :title="state.publishTargetPicker.title">{{ state.publishTargetPicker.title }}</strong>
            </span>
          </div>

          <div class="works-publish-summary">
            <span>当前目标</span>
            <strong :title="publishTargetSummary">{{ publishTargetSummary }}</strong>
          </div>
        </AppCard>

        <div class="works-publish-main">
          <AppCard :padded="false" class="works-publish-section works-publish-section--platform" aria-label="发布平台">
            <header>
              <strong>选择平台</strong>
              <span class="works-publish-count-tag is-platform">
                {{ state.publishTargetPicker.lockedPlatform ? "已指定" : `${publishCandidatePlatforms.length} 个可选` }}
              </span>
            </header>
            <div class="works-publish-choice-list">
              <button
                v-for="platform in publishCandidatePlatforms"
                :key="platform.key"
                class="works-publish-choice studio-card-base studio-card-base--interactive"
                :class="{
                  'studio-card-base--active': isPublishPlatformActive(platform.key),
                  'studio-card-base--disabled': state.publishTargetPicker.lockedPlatform,
                }"
                type="button"
                :disabled="state.publishTargetPicker.lockedPlatform"
                @click="emit('update-publish-target-platform', platform.key)"
              >
                <PlatformLogo :entry="platform" size="small" />
                <span>{{ platform.label }}</span>
                <Check v-if="isPublishPlatformActive(platform.key)" />
              </button>
            </div>
          </AppCard>

          <AppCard :padded="false" class="works-publish-section works-publish-section--creation" aria-label="创作类型">
            <header>
              <strong>选择创作类型</strong>
              <span class="works-publish-count-tag is-creation">
                {{
                  state.publishTargetPicker.lockedCreationType ? "已指定" : `${publishCreationOptions.length} 个可选`
                }}
              </span>
            </header>
            <div class="works-publish-choice-list">
              <button
                v-for="item in publishCreationOptions"
                :key="item.key"
                class="works-publish-choice studio-card-base studio-card-base--interactive"
                :class="{
                  'studio-card-base--active': isPublishCreationActive(item.key),
                  'studio-card-base--disabled': state.publishTargetPicker.lockedCreationType,
                }"
                type="button"
                :disabled="state.publishTargetPicker.lockedCreationType"
                @click="emit('update-publish-target-creation-type', item.key)"
              >
                <component
                  :is="item.previewType === 'video' ? Video : item.previewType === 'image' ? Image : FileText"
                />
                <span>{{ item.label }}</span>
                <Check v-if="isPublishCreationActive(item.key)" />
              </button>
            </div>
          </AppCard>

          <AppCard :padded="false" class="works-publish-section works-publish-account-section" aria-label="发布账号">
            <header>
              <strong>选择账号</strong>
              <span class="works-publish-count-tag is-account">
                {{ publishSelectedPlatform.label }} · {{ publishAccountOptions.length }} 个
              </span>
            </header>
            <div v-if="state.platformAccountsLoading" class="works-publish-empty">
              <UserRound />
              <strong>正在加载账号</strong>
            </div>
            <div v-else-if="state.platformAccountsError" class="works-publish-empty">
              <UserRound />
              <strong>{{ state.platformAccountsError }}</strong>
              <AppButton size="small" @click="emit('open-publish-account-settings')">账号设置</AppButton>
            </div>
            <div v-else-if="publishAccountOptions.length" class="works-publish-account-list">
              <button
                v-for="account in publishAccountOptions"
                :key="accountId(account)"
                class="works-publish-account studio-card-base studio-card-base--interactive"
                :class="{ 'studio-card-base--active': isPublishAccountActive(account) }"
                type="button"
                @click="emit('update-publish-target-account', accountId(account))"
              >
                <PlatformLogo :entry="publishSelectedPlatform" size="small" />
                <span>
                  <strong>{{ accountName(account) }}</strong>
                  <small>{{ account.platformLabel || publishSelectedPlatform.label }}</small>
                </span>
                <Check v-if="isPublishAccountActive(account)" />
              </button>
            </div>
            <div v-else class="works-publish-empty">
              <UserRound />
              <strong>当前平台暂无账号</strong>
              <span>{{ publishSelectedPlatform.label }}</span>
              <AppButton size="small" type="primary" @click="emit('open-publish-account-settings')">
                去配置账号
              </AppButton>
            </div>
          </AppCard>
        </div>
      </div>

      <template #footer>
        <AppButton :disabled="state.publishTargetSubmitting" @click="emit('close-publish-target-picker')">
          取消
        </AppButton>
        <AppButton
          type="primary"
          :disabled="publishConfirmDisabled"
          :loading="state.publishTargetSubmitting"
          @click="emit('confirm-publish-target')"
        >
          继续发布
        </AppButton>
      </template>
    </AppModal>

    <AppConfirmModal
      :open="state.deleteConfirm.open"
      :confirm-loading="deleteBusy"
      :description="deleteConfirmDescription"
      ok-text="确认删除"
      :target="deleteConfirmMeta"
      target-label="将要删除"
      :title="deleteConfirmTitle"
      @cancel="emit('close-delete-confirm')"
      @confirm="emit('confirm-delete')"
      @update:open="updateDeleteConfirmOpen"
    />
  </div>
</template>

<style scoped src="../styles/DraftsPageView.css"></style>
