export interface InspirationRecord {
  [key: string]: unknown;
}

export interface InspirationPagination extends InspirationRecord {
  hasMore?: boolean | undefined;
  limit?: number | undefined;
  nextOffset?: number | undefined;
  offset?: number | undefined;
  total?: number | undefined;
}

export interface InspirationIdea extends InspirationRecord {
  cacheStatus?: string | undefined;
  channelItemId?: string | number | undefined;
  channelItemKey?: string | undefined;
  channelKey?: string | undefined;
  channelName?: string | undefined;
  contentType?: string | undefined;
  coverEvidence?: InspirationRecord | undefined;
  heatScore?: number | undefined;
  id?: string | number | undefined;
  displayTitle?: string | undefined;
  fieldCoverage?: InspirationRecord | undefined;
  firstSeenAt?: string | undefined;
  fitLabel?: string | undefined;
  image?: string | undefined;
  imageUrl?: string | undefined;
  lastSeenAt?: string | undefined;
  heatConfidence?: number | undefined;
  heatEvidence?: InspirationRecord | undefined;
  heatRankNo?: number | undefined;
  heatReason?: string | undefined;
  industries?: InspirationRecord[] | undefined;
  partial?: boolean | undefined;
  platformKey?: string | undefined;
  platformLogoUrl?: string | undefined;
  platformName?: string | undefined;
  platformChannels?: InspirationRecord[] | undefined;
  sourceLabels?: string[] | undefined;
  rankDelta?: number | undefined;
  rankDelta1h?: number | undefined;
  rankNo?: number | undefined;
  publishedAt?: string | undefined;
  rawHeatText?: string | undefined;
  rawHeatValue?: number | undefined;
  source?: string | undefined;
  channelCoverageCount?: number | undefined;
  sourceHost?: string | undefined;
  region?: string | undefined;
  regionLabel?: string | undefined;
  sourceUrl?: string | undefined;
  summary?: string | undefined;
  tags?: unknown[] | undefined;
  timeLabel?: string | undefined;
  timeEvidence?: InspirationRecord | undefined;
  title?: string | undefined;
  trendStatus?: string | undefined;
  translatedTitle?: string | undefined;
  url?: string | undefined;
}

export interface InspirationChannel extends InspirationRecord {
  platformLogoUrl?: string | undefined;
  count?: number | undefined;
  key?: string | undefined;
  label?: string | undefined;
  name?: string | undefined;
  source?: string | undefined;
}
