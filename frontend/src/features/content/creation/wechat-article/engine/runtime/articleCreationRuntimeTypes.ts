import type { Ref } from "vue";
import type { RouteLocationRaw } from "vue-router";

import type {
  HotspotItem as SourceHotspotItem,
  HotspotListQuery,
  HotspotPagination as SourceHotspotPagination,
} from "@/features/inspiration/hotspot";
import type { ArticleTemplateSource } from "@/features/content/editor";
import type {
  ArticlePayload as StreamQualityArticlePayload,
  NotifyApi as StreamNotifyApi,
  QualityPayload,
  StreamQualityDistribution,
  StreamQualityHumanizer,
  StreamQualityParagraph,
} from "./streamQualityTypes";

export interface ArticleRuntimeRecord {
  [key: string]: unknown;
}
export type MaybePromise<T = unknown> = T | Promise<T>;
export type WritableRef<T> = {
  value: T;
};
export type ArticleId = string | number | null | undefined;
export type TaskId = string | number | null | undefined;
export type RouteLike = {
  fullPath?: string | undefined;
  query: ArticleRuntimeRecord;
};
export type RouterLike = {
  push: (target: RouteLocationRaw) => MaybePromise;
  replace: (target: RouteLocationRaw) => MaybePromise;
};
export interface AccountLike extends ArticleRuntimeRecord {
  defaultTheme?: string | null | undefined;
  id?: string | number | null | undefined;
  name?: string | undefined;
  notes?: unknown | undefined;
}
export interface ShellSessionLike extends ArticleRuntimeRecord {
  activePlatformAccountId?: string | number | null | undefined;
  activeWorkspace?: ArticleRuntimeRecord | null | undefined;
  accounts?: AccountLike[] | undefined;
  workspaces?: ArticleRuntimeRecord[] | undefined;
}
export type WordCountOption = {
  label?: string | undefined;
  value?: string | undefined;
};
export type HotspotTags = {
  join: ((separator?: string) => string) | undefined;
};
export type HotspotLike = SourceHotspotItem &
  ArticleRuntimeRecord & {
    tags?: HotspotTags | string[] | null | undefined;
  };
export type HotspotIdentity = {
  id?: unknown | undefined;
  title?: unknown | undefined;
};
export type HotspotPaginationInput = Partial<SourceHotspotPagination>;
export type HotspotPaginationState = {
  hasMore: boolean;
  limit: number;
  nextOffset: number;
  offset: number;
  total: number;
};
export interface TemplateLike extends ArticleTemplateSource, ArticleRuntimeRecord {
  name?: string | undefined;
}
export interface ArticleSourcePayload extends ArticleRuntimeRecord {
  contentFormat?: string | undefined;
  contentPlan?: unknown | undefined;
  followEnabled?: unknown | undefined;
  followText?: string | undefined;
  riskMode?: unknown | undefined;
  riskText?: string | undefined;
  runQualityCheck?: unknown | undefined;
  templateKey?: string | undefined;
  templateKind?: string | undefined;
  templateLabel?: string | undefined;
  wordCountRange?: string | undefined;
}
export interface ArticleContentPlan extends ArticleRuntimeRecord {
  editorBrief?: ArticleRuntimeRecord | null | undefined;
  editor_brief?: ArticleRuntimeRecord | null | undefined;
  visualPlan?: ArticleRuntimeRecord | null | undefined;
  visual_plan?: ArticleRuntimeRecord | null | undefined;
}
export interface ArticleRecord extends StreamQualityArticlePayload, ArticleRuntimeRecord {
  contentPlan?: unknown | undefined;
  createdAt?: Date | number | string | undefined;
  htmlContent?: string | undefined;
  id?: ArticleId | undefined;
  lastTaskId?: TaskId | undefined;
  markdownContent?: string | undefined;
  quality?: QualityPayload | null | undefined;
  sourcePayload?: ArticleSourcePayload | null | undefined;
  sourceType?: string | undefined;
  status?: string | undefined;
  themeName?: string | undefined;
  title?: string | undefined;
  updatedAt?: Date | number | string | undefined;
}
export interface ArticleInlineImages extends ArticleRuntimeRecord {
  taskId?: string | number | undefined;
}
export interface ArticleTaskOutput extends ArticleRuntimeRecord {
  inlineImages?: ArticleInlineImages | null | undefined;
}
export interface ArticleTaskRecord extends ArticleRuntimeRecord {
  id?: TaskId | undefined;
  output?: ArticleTaskOutput | null | undefined;
  type?: string | undefined;
}
export interface ArticlePayloadState extends ArticleRuntimeRecord {
  account: AccountLike | null;
  accounts: AccountLike[];
  draftQuota: unknown;
  hotspots: HotspotLike[];
  learnedTemplates: TemplateLike[];
  styles: TemplateLike[];
  systemTemplates: TemplateLike[];
  themes: TemplateLike[];
}
export interface ArticleDraftData extends ArticleRuntimeRecord {
  account?: AccountLike | null | undefined;
  accounts?: AccountLike[] | undefined;
  article?: ArticleRecord | null | undefined;
  articleTasks?: ArticleTaskRecord[] | undefined;
  draftQuota?: unknown | undefined;
  hotspots?: HotspotLike[] | undefined;
  hotspotPagination?: HotspotPaginationInput | undefined;
  learnedTemplates?: TemplateLike[] | undefined;
  previewDoc?: string | undefined;
  pagination?: {
    ideas?: HotspotPaginationInput | undefined;
  };
  prefillHotspot?: unknown | undefined;
  prefillHotspotId?: unknown | undefined;
  prefillSourceType?: string | undefined;
  session?: {
    accounts?: AccountLike[] | undefined;
  };
  styles?: TemplateLike[] | undefined;
  systemTemplates?: TemplateLike[] | undefined;
  themes?: TemplateLike[] | undefined;
}
export interface HotspotListPayload extends ArticleRuntimeRecord {
  hotspots?: HotspotLike[] | undefined;
  items?: HotspotLike[] | undefined;
  pagination?: HotspotPaginationInput | undefined;
}
export type ArticleFormState = {
  contentFormat: string;
  contentForm: string;
  coreViewpoint: string;
  customTitle: string;
  followEnabled: boolean;
  followText: string;
  hotspotId: string;
  hotspotTitle: string;
  keywords: string;
  outline: string;
  referenceLinks: string;
  riskMode: string;
  riskTips: string;
  riskText: string;
  runQualityCheck: boolean;
  sourceExcerptManual: string;
  sourceType: string;
  sourceUrl: string;
  targetAccountId: string;
  targetPlatformKey: string;
  templateKey: string;
  templateKind: string;
  templateLabel: string;
  themeName: string;
  wordCountRange: string;
};
export interface ArticleStreamState extends ArticleRuntimeRecord {
  active: boolean;
  articleId: ArticleId;
  articleTitle: string;
  commandError: string;
  commandId: TaskId;
  completed: boolean;
  compositeScore: unknown;
  contentFormat: string;
  contentPlan: unknown;
  controller: AbortController | null;
  failed: boolean;
  firstTextReceived: boolean;
  inlineImages: ArticleInlineImages | null;
  inlineImagesTaskId: TaskId;
  markdown: string;
  message: string;
  persistedContentFormat: string;
  persistedMarkdown: string;
  persistedTitle: string;
  previewDoc: string;
  previewLoading: boolean;
  qualityDistribution: StreamQualityDistribution | null;
  qualityHumanizer: StreamQualityHumanizer | null;
  qualityLabel: string;
  qualityMode: string;
  qualityParagraphs: StreamQualityParagraph[];
  qualitySections: unknown[];
  qualitySource: string;
  rawContent: string;
  stage: string;
  status: string;
  taskId: TaskId;
}
export interface UploadFileLike {
  arrayBuffer?: Blob["arrayBuffer"] | undefined;
  bytes?: Blob["bytes"] | undefined;
  name?: string | undefined;
  originFileObj?: Blob | undefined;
  size?: number | undefined;
  slice?: Blob["slice"] | undefined;
  status?: string | undefined;
  stream?: Blob["stream"] | undefined;
  text?: Blob["text"] | undefined;
  type?: string | undefined;
  uid?: string | undefined;
}
export interface TemplateOptionLike extends ArticleRuntimeRecord {
  scope?: string | undefined;
}
export type ArticleCreationStateOptions = {
  contentFormat?: unknown | undefined;
  hotspotPageSize?: unknown | undefined;
};
export type ArticleCreationDerivedStateOptions = {
  form?: ArticleFormState | undefined;
  payload?: ArticlePayloadState | undefined;
  shellSession?: Ref<ShellSessionLike | null> | ShellSessionLike | null | undefined;
  wordCountOptions?: WordCountOption[] | undefined;
};
export type NotifyApi = Partial<StreamNotifyApi> & {
  error?: ((message: string) => void) | undefined;
  success?: ((message: string) => void) | undefined;
  warning?: ((message: string) => void) | undefined;
};
export type HotspotSelectorOptions = {
  form?: ArticleFormState | undefined;
  getHotspots?: ((query: HotspotListQuery) => Promise<HotspotListPayload>) | undefined;
  loadingMore?: WritableRef<boolean> | undefined;
  notify?: NotifyApi | undefined;
  pageSize?: unknown | undefined;
  pagination?: HotspotPaginationState | undefined;
  payload?: ArticlePayloadState | undefined;
};
export type ArticleDraftLoaderOptions = {
  applyHotspotPagination?: ((raw: HotspotPaginationInput, loadedCount?: number) => unknown) | undefined;
  applyHotspotSelection?: ((identity?: HotspotIdentity) => unknown) | undefined;
  loadInitialHotspots?: (() => Promise<unknown>) | undefined;
  applyQualityPayload?:
    | ((quality?: QualityPayload | null, article?: StreamQualityArticlePayload | null) => unknown)
    | undefined;
  applyTailChoicesFromAccount?: (
    account: AccountLike | null | undefined,
    sourcePayload?: ArticleSourcePayload | null
  ) => unknown;
  clearPreviewSelectionState?: (() => unknown) | undefined;
  editingArticleId?: WritableRef<ArticleId> | undefined;
  ensureTemplateSelection?: (() => unknown) | undefined;
  form?: ArticleFormState | undefined;
  incrementStreamEditorRenderVersion?: (() => unknown) | undefined;
  loading?: WritableRef<boolean> | undefined;
  normalizeHtmlSource?: ((html: unknown, title?: string) => string) | undefined;
  notify?: StreamNotifyApi | undefined;
  payload?: ArticlePayloadState | undefined;
  refreshShellSession?: (() => MaybePromise) | undefined;
  resetPreviewHistory?: (() => unknown) | undefined;
  resetStream?: (() => unknown) | undefined;
  route?: RouteLike | undefined;
  router?: RouterLike | undefined;
  selectedAccountId?: WritableRef<string | number | null> | undefined;
  startInlineImagesPolling?:
    | ((inlineImages: ArticleInlineImages | null, options?: { articleId?: ArticleId }) => unknown)
    | undefined;
  stream?: ArticleStreamState | undefined;
  updateInlineImagesState?: ((inlineImages: unknown) => unknown) | undefined;
};
export type SyncCompletedStreamOptions = {
  articleId?: ArticleId | undefined;
  message?: string | undefined;
};
export type ArticleComposerActionsOptions = {
  accountSwitching?: WritableRef<boolean> | undefined;
  fileList?: WritableRef<UploadFileLike[]> | undefined;
  form?: ArticleFormState | undefined;
  load?: (() => MaybePromise) | undefined;
  notify?: StreamNotifyApi | undefined;
  payload?: ArticlePayloadState | undefined;
  refreshShellSession?: (() => MaybePromise) | undefined;
  route?: RouteLike | undefined;
  router?: RouterLike | undefined;
  selectedHotspot?: Ref<HotspotLike | null> | undefined;
};
export type ArticleCreationFlowOptions = {
  creatingBlankDraft?: WritableRef<boolean> | undefined;
  ensureTemplateAssetPack?: (() => MaybePromise) | undefined;
  fileList?: WritableRef<UploadFileLike[]> | undefined;
  form?: ArticleFormState | undefined;
  getBlankPreviewDoc?: (() => string) | undefined;
  handleStreamEvent?: ((event: unknown) => unknown) | undefined;
  notify?: StreamNotifyApi | undefined;
  reconcileStreamState?: ((options?: StreamReconcileOptions) => MaybePromise) | undefined;
  replaceRouteForBlankDraft?: (() => MaybePromise) | undefined;
  resetStream?: (() => unknown) | undefined;
  route?: RouteLike | undefined;
  saveStreamDraft?: ((options?: StreamDraftSaveOptions) => Promise<boolean>) | undefined;
  scrollToTop?: (() => unknown) | undefined;
  selectedHotspot?: Ref<HotspotLike | null> | undefined;
  selectedTemplateOption?: WritableRef<TemplateOptionLike | null> | undefined;
  shellSession?: Ref<ShellSessionLike | null> | ShellSessionLike | null | undefined;
  stream?: ArticleStreamState | undefined;
  submitting?: WritableRef<boolean> | undefined;
  waitForStreamTypingToFinish?: ((timeoutMs?: unknown) => MaybePromise) | undefined;
  syncCompletedStreamFromServer?: ((options?: SyncCompletedStreamOptions) => Promise<boolean>) | undefined;
};
export type StreamReconcileOptions = ArticleRuntimeRecord;
export interface StreamDraftSaveOptions extends ArticleRuntimeRecord {
  silent?: boolean | undefined;
  syncRoute?: boolean | undefined;
}
export type ArticleComposerFormField =
  | "customTitle"
  | "followEnabled"
  | "followText"
  | "hotspotId"
  | "keywords"
  | "riskMode"
  | "riskText"
  | "runQualityCheck"
  | "sourceExcerptManual"
  | "sourceUrl"
  | "wordCountRange";
