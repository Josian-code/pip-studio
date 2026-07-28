import type { PlatformId } from "@/features/execution/command";

export interface ContentLibraryRecord {
  [key: string]: unknown;
}

export interface DraftWorkItem extends ContentLibraryRecord {
  id?: string | number | undefined;
  articleId?: string | number | undefined;
  compositeScore?: unknown | undefined;
  contentKind?: string | undefined;
  creationSubtype?: string | undefined;
  creationSubtypeKey?: string | undefined;
  creationType?: string | undefined;
  creationTypeKey?: string | undefined;
  coverUrl?: string | undefined;
  draftId?: string | number | undefined;
  key?: string | undefined;
  lastTaskId?: string | number | null | undefined;
  platformContentType?: string | undefined;
  platformKey?: string | undefined;
  publishedMediaId?: string | undefined;
  qualityHumanizerLabels?: string[] | undefined;
  qualityHumanizerSummary?: string | undefined;
  qualityLabel?: string | undefined;
  sourceType?: string | undefined;
  sourceTypeLabel?: string | undefined;
  socialContentType?: string | undefined;
  socialCreationType?: string | undefined;
  socialPlatformKey?: string | undefined;
  status?: string | undefined;
  statusLabel?: string | undefined;
  stickerDraftId?: string | number | undefined;
  summary?: string | undefined;
  targetPlatformKey?: string | undefined;
  themeName?: string | undefined;
  title?: string | undefined;
  type?: string | undefined;
  updatedAt?: string | undefined;
  variantType?: string | undefined;
  workType?: string | undefined;
  workTypeKey?: string | undefined;
}

export type WorksCategoryKey = "all" | "favorite" | "social" | "article" | "image" | "video" | "music";
export type WorksSortKey = "updated" | "created" | "title" | "custom";
export type WorksSortDirection = "asc" | "desc";
export type WorksViewMode = "card" | "list";

export interface WorksCategoryTab {
  key: WorksCategoryKey;
  label: string;
  count: number;
}

export interface WorksFolder {
  id: string;
  name: string;
  parentId?: string | undefined;
  pinned?: boolean | undefined;
  createdAt: string;
  updatedAt: string;
}

export interface WorksFolderStorage {
  folders?: WorksFolder[] | undefined;
  folderOrderIds?: string[] | undefined;
  favoriteWorkKeys?: string[] | undefined;
  workOrderKeys?: string[] | undefined;
  workFolderMap?: Record<string, string> | undefined;
}

export interface WorksLibraryEntry {
  id: string;
  key: string;
  kind: "folder" | "work";
  folder?: WorksFolder | undefined;
  item?: DraftWorkItem | undefined;
  title: string;
  summary: string;
  categoryLabel: string;
  statusLabel: string;
  updatedAt: string;
  workCount?: number | undefined;
}

export interface StickerDraft extends ContentLibraryRecord {
  id?: string | number | undefined;
  plan?: ContentLibraryRecord | null | undefined;
  createdAt?: string | undefined;
  updatedAt?: string | undefined;
}

export interface DraftsPayload extends ContentLibraryRecord {
  ok?: boolean | undefined;
  session?: ContentLibraryRecord | undefined;
  account?: ContentLibraryRecord | null | undefined;
  drafts?: DraftWorkItem[] | undefined;
  draftQuota?: ContentLibraryRecord | undefined;
  message?: string | undefined;
  deleted?: boolean | undefined;
  deletedCount?: number | undefined;
}

export interface DeleteCommandPayload {
  commandId: string | number;
}

export interface ContentItemResponse extends ContentLibraryRecord {
  platformAccountId?: PlatformId | null | undefined;
  contentItemId: PlatformId;
  contentType?: string | undefined;
  createTime?: string | undefined;
  lastJobId?: PlatformId | null | undefined;
  metaJson?: string | undefined;
  sourceJson?: string | undefined;
  sourceType?: string | undefined;
  status?: string | undefined;
  summary?: string | undefined;
  title?: string | undefined;
  updateTime?: string | undefined;
  workspaceId?: PlatformId | undefined;
}

export interface ContentBodyResponse extends ContentLibraryRecord {
  bodyType?: string | undefined;
  caption?: string | undefined;
  contentBodyId: PlatformId;
  contentFormat?: string | undefined;
  contentItemId: PlatformId;
  htmlContent?: string | undefined;
  markdownContent?: string | undefined;
  payloadJson?: string | undefined;
  planJson?: string | undefined;
  status?: string | undefined;
  summary?: string | undefined;
  tagsJson?: string | undefined;
  title?: string | undefined;
  updateTime?: string | undefined;
  versionNo?: number | string | undefined;
}

export interface PlatformContentVariantResponse extends ContentLibraryRecord {
  bodyFormat?: string | undefined;
  bodyJson?: string | undefined;
  platformAccountId?: PlatformId | null | undefined;
  contentItemId: PlatformId;
  externalRefId?: string | undefined;
  platformKey?: string | undefined;
  status?: string | undefined;
  title?: string | undefined;
  variantId: PlatformId;
  variantType?: string | undefined;
}

export interface MediaAssetResponse extends ContentLibraryRecord {
  assetType?: string | undefined;
  platformAccountId?: PlatformId | null | undefined;
  contentItemId?: PlatformId | null | undefined;
  contentType?: string | undefined;
  fileName?: string | undefined;
  height?: number | string | undefined;
  mediaAssetId: PlatformId;
  publicUrl?: string | undefined;
  sizeBytes?: number | string | undefined;
  sourceType?: string | undefined;
  status?: string | undefined;
  storageKey?: string | undefined;
  storageKind?: string | undefined;
  width?: number | string | undefined;
}

export interface ContentItemListQuery {
  contentType?: string | undefined;
  limit?: number | undefined;
  offset?: number | undefined;
  status?: string | undefined;
  workspaceId?: PlatformId | undefined;
}

export interface ContentItemListResponse extends ContentLibraryRecord {
  items?: ContentItemResponse[] | undefined;
}

export interface ContentItemDetailQuery {
  contentItemId: PlatformId;
}

export interface ContentItemDetailResponse extends ContentLibraryRecord {
  bodies?: ContentBodyResponse[] | undefined;
  item?: ContentItemResponse | null | undefined;
  mediaAssets?: MediaAssetResponse[] | undefined;
  primaryBody?: ContentBodyResponse | null | undefined;
  variants?: PlatformContentVariantResponse[] | undefined;
}
