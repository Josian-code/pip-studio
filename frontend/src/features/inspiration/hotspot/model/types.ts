import type {
  InspirationChannel,
  InspirationIdea,
  InspirationPagination,
  InspirationRecord,
} from "@/entities/inspiration";
import type {
  HotspotDetail,
  HotspotArticlePreview,
  HotspotExpansion,
  HotspotFailedChannel,
  HotspotChannelHealthSummary,
  HotspotTrendPayload,
  InspirationSubscriptionDetail,
} from "../api";

export interface IdeasState {
  loading: boolean;
  loadingMore: boolean;
  shuffling: boolean;
  filling: boolean;
  error: string;
  items: InspirationIdea[];
  channels: InspirationChannel[];
  industries: InspirationChannel[];
  pagination: InspirationPagination;
  hotspotCacheStatus: string;
  hotspotFetchedAt: string;
  hotspotPartial: boolean;
  hotspotStaleAt: string;
  hotspotFailedChannels: HotspotFailedChannel[];
  hotspotRefreshRecommended: boolean;
  hotspotRefreshLoading: boolean;
  hotspotNextRefreshAt: string;
  hotspotRateLimited: boolean;
  hotspotCooldownSeconds: number;
  hotspotRetryAfterAt: string;
  hotspotChannelHealthSummary: HotspotChannelHealthSummary;
  hotspotLastRefreshSummary: InspirationRecord;
  hotspotDetailOpen: boolean;
  hotspotDetailLoading: boolean;
  hotspotDetailError: string;
  hotspotDetail: HotspotDetail | null;
  hotspotSourceContentError: string;
  hotspotSourceContentLoading: boolean;
  hotspotSourceDetail: InspirationSubscriptionDetail | null;
  hotspotSourceError: string;
  hotspotSourceItemId?: string | number | undefined;
  hotspotSourceLoading: boolean;
  hotspotArticlePreviewLoading: boolean;
  hotspotArticlePreviewError: string;
  hotspotArticlePreview: HotspotArticlePreview | null;
  hotspotTrendLoading: boolean;
  hotspotTrendError: string;
  hotspotTrend: HotspotTrendPayload | null;
  hotspotExpansionLoading: boolean;
  hotspotExpansionError: string;
  hotspotExpansions: HotspotExpansion[];
  hotspotExpansionGenerating: boolean;
  hotspotExpansionSelecting: boolean;
}

export interface IdeasPayload extends InspirationRecord {
  items?: InspirationIdea[] | undefined;
  channels?: InspirationChannel[] | undefined;
  cacheStatus?: string | undefined;
  cooldownSeconds?: number | undefined;
  failedChannels?: HotspotFailedChannel[] | undefined;
  fetchedAt?: string | undefined;
  nextRefreshAt?: string | undefined;
  partial?: boolean | undefined;
  pagination?:
    | (InspirationPagination & {
        ideas?: InspirationPagination | undefined;
      })
    | undefined;
  rateLimited?: boolean | undefined;
  refreshRecommended?: boolean | undefined;
  retryAfterAt?: string | undefined;
  staleAt?: string | undefined;
  channelHealthSummary?: HotspotChannelHealthSummary | undefined;
  hotspotInventory?: InspirationRecord | undefined;
}
