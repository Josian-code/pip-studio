import { reactive, ref } from "vue";
import { defineStore } from "pinia";

import type {
  ContentLibraryRecord,
  DraftWorkItem,
  DraftsPayload,
  StickerDraft,
  WorksCategoryKey,
  WorksFolder,
  WorksSortDirection,
  WorksSortKey,
  WorksViewMode,
} from "../../types";

export interface DeleteConfirmState {
  open: boolean;
  mode: string;
  item: ContentLibraryRecord | null;
}

export interface FolderComposerState {
  open: boolean;
  mode: "create" | "group" | "";
  name: string;
  pendingWorkKeys: string[];
}

export type FolderDropPosition = "before" | "after" | "inside" | "";

export interface DraftPublishAccountItem extends ContentLibraryRecord {
  id?: string | number | undefined;
  name?: string | undefined;
  platformKey?: string | undefined;
  platformLabel?: string | undefined;
  active?: boolean | undefined;
}

export interface DraftPublishTargetCandidateState {
  platformKey: string;
  creationType: string;
  preferred?: boolean | undefined;
}

export interface DraftPublishTargetPickerState {
  open: boolean;
  workKey: string;
  contentItemId: string;
  title: string;
  mode: "social" | "generic" | "";
  lockedPlatform: boolean;
  lockedCreationType: boolean;
  platformKey: string;
  creationType: string;
  accountId: string;
  candidates: DraftPublishTargetCandidateState[];
}

export interface DraftsState {
  loading: boolean;
  error: string;
  payload: DraftsPayload | null;
  stickerDrafts: StickerDraft[];
  platformAccounts: DraftPublishAccountItem[];
  platformAccountsLoading: boolean;
  platformAccountsError: string;
  deletingId: string | number | null;
  deletingAll: boolean;
  deleteConfirm: DeleteConfirmState;
  activeCategory: WorksCategoryKey;
  activeSocialContentType: string;
  activeSocialPlatform: string;
  activeFolderId: string;
  folders: WorksFolder[];
  folderOrderIds: string[];
  favoriteWorkKeys: string[];
  workOrderKeys: string[];
  workFolderMap: Record<string, string>;
  searchText: string;
  sortBy: WorksSortKey;
  sortDirection: WorksSortDirection;
  viewMode: WorksViewMode;
  dragFolderId: string;
  dragWorkKey: string;
  dragOverFolderId: string;
  dragOverFolderPosition: FolderDropPosition;
  dragOverFolderSortId: string;
  dragOverWorkKey: string;
  folderComposer: FolderComposerState;
  publishTargetPicker: DraftPublishTargetPickerState;
  publishTargetSubmitting: boolean;
}

function createDeleteConfirmState(): DeleteConfirmState {
  return {
    open: false,
    mode: "",
    item: null,
  };
}

function createFolderComposerState(): FolderComposerState {
  return {
    open: false,
    mode: "",
    name: "",
    pendingWorkKeys: [],
  };
}

function createPublishTargetPickerState(): DraftPublishTargetPickerState {
  return {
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

function createDraftsState(): DraftsState {
  return {
    loading: true,
    error: "",
    payload: null,
    stickerDrafts: [],
    platformAccounts: [],
    platformAccountsLoading: false,
    platformAccountsError: "",
    deletingId: null,
    deletingAll: false,
    deleteConfirm: createDeleteConfirmState(),
    activeCategory: "all",
    activeSocialContentType: "all",
    activeSocialPlatform: "all",
    activeFolderId: "",
    folders: [],
    folderOrderIds: [],
    favoriteWorkKeys: [],
    workOrderKeys: [],
    workFolderMap: {},
    searchText: "",
    sortBy: "updated",
    sortDirection: "desc",
    viewMode: "card",
    dragFolderId: "",
    dragWorkKey: "",
    dragOverFolderId: "",
    dragOverFolderPosition: "",
    dragOverFolderSortId: "",
    dragOverWorkKey: "",
    folderComposer: createFolderComposerState(),
    publishTargetPicker: createPublishTargetPickerState(),
    publishTargetSubmitting: false,
  };
}

export const useContentLibraryStore = defineStore("contentLibrary", () => {
  const draftsState = reactive<DraftsState>(createDraftsState());
  const draftsActiveWorksKind = ref("article");

  function resetDraftsState() {
    Object.assign(draftsState, createDraftsState());
    draftsActiveWorksKind.value = "article";
  }

  return {
    draftsActiveWorksKind,
    draftsState,
    resetDraftsState,
  };
});

export type { DraftWorkItem, DraftsPayload, StickerDraft };
