export interface StickerRecord {
  [key: string]: unknown;
}

export type AccountId = number | string | null;

export interface StickerAccount extends StickerRecord {
  id?: unknown | undefined;
  name?: unknown | undefined;
}

export interface StickerHotspot extends StickerRecord {
  displayTitle?: unknown | undefined;
  id?: unknown | undefined;
  source?: unknown | undefined;
  summary?: unknown | undefined;
  tags?: unknown | undefined;
  title?: unknown | undefined;
  translatedTitle?: unknown | undefined;
}

export interface StickerDefaults extends StickerRecord {
  captionWords: number;
  imageCount: number;
  imageHeight: number;
  imageWidth: number;
  notes: string;
  ratio: string;
  sizeLabel: string;
}

export interface StickerCreatorContext {
  account: StickerAccount | null;
  defaults: StickerDefaults;
  hotspots: StickerHotspot[];
}

export interface StickerEditorContext {
  account: StickerAccount | null;
}

export interface StickerCreatorForm {
  captionWords: number;
  hotspotId: string;
  imageCount: number;
  imageHeight: number;
  imagePoints: string;
  imageRatioPreset: string;
  imageTitle: string;
  imageWidth: number;
  keyPoints: string;
  linkSummary: string;
  linkTitle: string;
  sourceType: string;
  sourceUrl: string;
  uploadText: string;
  uploadTitle: string;
}

export interface HotspotPagination {
  hasMore: boolean;
  limit: number;
  nextOffset: number;
  offset: number;
  total: number;
}

export interface StickerImage extends StickerRecord {
  imageCommandRequest?: StickerImageCommandRequest | undefined;
  mediaAssetId?: string | number | null | undefined;
  contentGoal?: string | undefined;
  generating?: boolean | undefined;
  id: string;
  imageCopy?: string | undefined;
  layout?: string | undefined;
  name?: string | undefined;
  notes?: string | undefined;
  order?: number | undefined;
  prompt?: string | undefined;
  ratio?: string | undefined;
  role?: string | undefined;
  title?: string | undefined;
  url?: string | undefined;
}

export interface StickerImageCommandInput {
  contentItemId: string | number | null;
  promptHash: string;
  ratio: string;
}

export interface StickerImageCommandRequest {
  idempotencyKey: string;
  workspaceId: string;
  accountId: string;
  input: StickerImageCommandInput;
  commandId?: string | number | null | undefined;
}

export interface StickerPlan extends StickerRecord {
  caption?: string | undefined;
  communicationGoal?: unknown | undefined;
  contentItemId?: string | number | null | undefined;
  images: StickerImage[];
  publishPackageId?: string | number | null | undefined;
  ratio?: string | undefined;
  readerTakeaway?: unknown | undefined;
  sourceType?: string | undefined;
  tags?: unknown[] | undefined;
  textPrompt?: string | undefined;
  thinking?: Array<number | string> | undefined;
  title?: string | undefined;
  titleCandidates?: string[] | undefined;
  usedModel?: boolean | undefined;
}

export interface StickerDraftPayload extends StickerRecord {
  autoGenerateImages?: boolean | undefined;
  captionWords?: number | string | undefined;
  commandId?: string | number | null | undefined;
  contentItemId?: string | number | null | undefined;
  hotspotId?: string | number | null | undefined;
  hotspotSummary?: unknown | undefined;
  hotspotTitle?: unknown | undefined;
  imageCount?: number | string | undefined;
  imageHeight?: number | undefined;
  imagePoints?: unknown | undefined;
  imageTitle?: unknown | undefined;
  imageWidth?: number | undefined;
  keyPoints?: unknown | undefined;
  linkSummary?: unknown | undefined;
  linkTitle?: unknown | undefined;
  pendingPlan?: boolean | undefined;
  ratio?: string | undefined;
  sizeLabel?: string | undefined;
  sourceContentItemId?: string | number | null | undefined;
  sourceType?: string | undefined;
  sourceUrl?: unknown | undefined;
  publishPackageId?: string | number | null | undefined;
  tags?: unknown | undefined;
  uploadText?: unknown | undefined;
  uploadTitle?: unknown | undefined;
  uploadedImages?: unknown[] | undefined;
}

export interface UploadedStickerImage extends StickerRecord {
  mediaAssetId?: string | number | null | undefined;
  id: string;
  name: string;
  url: string;
}

export interface StickerSizeSelection extends StickerRecord {
  height: number;
  label: string;
  ratio: string;
  width: number;
}

export interface StickerPlanPayload extends StickerRecord {
  autoGenerateImages?: unknown | undefined;
  captionWords?: number | undefined;
  hotspotSummary?: unknown | undefined;
  hotspotTitle?: unknown | undefined;
  imageCount?: number | undefined;
  imageHeight?: number | undefined;
  imagePoints?: unknown | undefined;
  imageTitle?: unknown | undefined;
  imageWidth?: number | undefined;
  keyPoints?: unknown | undefined;
  linkSummary?: unknown | undefined;
  linkTitle?: unknown | undefined;
  pendingPlan?: boolean | undefined;
  ratio?: unknown | undefined;
  sizeLabel?: unknown | undefined;
  sourceContentItemId?: unknown | undefined;
  sourceType?: unknown | undefined;
  sourceUrl?: unknown | undefined;
  tags?: unknown | undefined;
  uploadText?: unknown | undefined;
  uploadTitle?: unknown | undefined;
  uploadedImages?: unknown[] | undefined;
}
