import type { ComputedRef, Ref } from "vue";
import type { AigcQualityPayload } from "@/features/content/aigc";

export type ArticleId = string | number | null | undefined;

export type RefLike<T = unknown> = Ref<T> | ComputedRef<T>;

export type NotifyMessage =
  | string
  | {
      content: string;
      duration?: number | undefined;
      key?: string | undefined;
    };

export type NotifyApi = {
  error: (message: NotifyMessage) => void;
  loading: (message: NotifyMessage) => void;
  success: (message: NotifyMessage) => void;
  warning: (message: NotifyMessage) => void;
};

export interface StreamQualityRecord {
  [key: string]: unknown;
}

export interface StreamQualityDistribution extends StreamQualityRecord {
  ai?: unknown | undefined;
  human?: unknown | undefined;
  suspect?: unknown | undefined;
}

export interface StreamQualityHumanizer extends StreamQualityRecord {
  summary?: string | undefined;
}

export interface StreamQualityParagraph extends StreamQualityRecord {
  label?: string | undefined;
  level?: string | undefined;
  reason?: string | undefined;
}

export interface QualityPayload extends AigcQualityPayload, StreamQualityRecord {
  distribution?: StreamQualityDistribution | null | undefined;
  humanizer?: StreamQualityHumanizer | null | undefined;
  llmDetection?: AigcQualityPayload["llmDetection"] | null | undefined;
  paragraphs?: StreamQualityParagraph[] | undefined;
  rewriteReport?: AigcQualityPayload["rewriteReport"] | null | undefined;
}

export interface ArticlePayload extends StreamQualityRecord {
  quality?: QualityPayload | null | undefined;
  status?: unknown | undefined;
}

export interface QualityCheckResult extends StreamQualityRecord {
  article?: ArticlePayload | null | undefined;
  message?: string | undefined;
  quality?: QualityPayload | null | undefined;
}

export type RewriteDetail = {
  rewrittenCount?: unknown | undefined;
  totalCount?: unknown | undefined;
};

export type ReduceAiReview = {
  changeRatio?: unknown | undefined;
  fastRewrite?: RewriteDetail | null | undefined;
  message?: string | undefined;
  noRewriteNeeded?: unknown | undefined;
  partialRewrite?: unknown | undefined;
  partialRewriteDetail?: RewriteDetail | null | undefined;
  reduceAiTierLabel?: string | undefined;
  standardRewrite?: RewriteDetail | false | null | undefined;
  weakRewrite?: unknown | undefined;
};

export interface EditorPayload extends QualityCheckResult {
  draftReview?: ReduceAiReview | null | undefined;
  needsFinalQualityCheck?: unknown | undefined;
  review?: ReduceAiReview | null | undefined;
}

export type StreamQualityState = {
  active?: boolean | undefined;
  articleId?: ArticleId | undefined;
  compositeScore?: unknown | undefined;
  failed?: boolean | undefined;
  markdown: string;
  qualityDistribution?: StreamQualityDistribution | null | undefined;
  qualityHumanizer?: StreamQualityHumanizer | null | undefined;
  qualityLabel?: unknown | undefined;
  qualityMode?: string | undefined;
  qualityParagraphs?: StreamQualityParagraph[] | undefined;
  qualitySections?: unknown[] | undefined;
  qualitySource?: unknown | undefined;
  status?: unknown | undefined;
};

export type StreamQualityStateOptions = {
  aiTasteMode: RefLike<unknown>;
  humanizingDraft: RefLike<boolean>;
  postReduceQualityRefreshing: RefLike<boolean>;
  publishingFromStream: RefLike<boolean>;
  qualityChecking: RefLike<boolean>;
  qualityOverlayEnabled?: Ref<boolean> | undefined;
  stream: StreamQualityState;
  streamNeedsSync: RefLike<boolean>;
  streamSaving: RefLike<boolean>;
};

export type StreamQualityActionsOptions = {
  aiReduceTier: Ref<string>;
  aiTasteMode: RefLike<unknown>;
  applyPreviewQualityMarks: (() => void) | undefined;
  applyQualityPayload: ((quality?: QualityPayload | null, article?: ArticlePayload | null) => void) | undefined;
  humanizingDraft: Ref<boolean>;
  hydrateExistingDraft: ((payload: EditorPayload, options?: { forceEditorRefresh?: boolean }) => void) | undefined;
  notify: NotifyApi;
  postReduceQualityRefreshing: Ref<boolean>;
  qualityChecking: Ref<boolean>;
  qualityOverlayEnabled: Ref<boolean>;
  saveStreamDraft: (options?: { silent?: boolean; syncRoute?: boolean }) => Promise<unknown> | undefined;
  shellSession?: unknown | undefined;
  stream: StreamQualityState;
  streamHasScore: RefLike<boolean>;
  streamNeedsSync: RefLike<boolean>;
  streamQualityModeMatches: RefLike<boolean>;
  streamQualityParagraphs: RefLike<StreamQualityParagraph[]>;
  streamQualityStale: RefLike<boolean>;
  streamQualityUsesLlm: RefLike<boolean>;
};

export type CancelQualityOptions = {
  silent?: boolean | undefined;
};

export type RefreshQualityOptions = {
  detector?: string | undefined;
  silent?: boolean | undefined;
};

export type PollQualityOptions = {
  articleId?: ArticleId | undefined;
  messageKey?: string | undefined;
  silent?: boolean | undefined;
};

export type AiReduceDropdownEvent = {
  key?: unknown | undefined;
};

export type PreviewQualityOverlayOptions = {
  autoApply?: boolean | undefined;
  getMarks?: (() => StreamQualityParagraph[]) | undefined;
  getPreviewDocument?: (() => Document | null) | undefined;
  isEnabled?: (() => boolean) | undefined;
  previewDocSource?: (() => unknown) | undefined;
};
