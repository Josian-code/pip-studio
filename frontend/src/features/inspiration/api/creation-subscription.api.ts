import { apiGet, apiPostJson } from "@/shared/api/request";
import type { CreativeBriefPreviewPayload } from "@/features/content/creation";
import { getHotspotDetail, getHotspots } from "../hotspot/api/hotspot.api";

/** 与灵感模块共用的列表展示信息，不携带全文。 */
export interface CreationInspirationPreview {
  summary?: string | null | undefined;
  coverUrl?: string | null | undefined;
  platformLogoUrl?: string | null | undefined;
  publishedTime?: string | null | undefined;
}

/** 创作入口只消费摘要和无损 ID，不依赖旧订阅流的大整数数值序列化。 */
export interface InspirationCreationSubscriptionItem extends CreationInspirationPreview {
  itemId: string;
  channelName: string | null;
  inspirationType: string;
  title: string | null;
}

export interface InspirationCreationSubscriptionPage {
  items: InspirationCreationSubscriptionItem[];
  hasMore: boolean;
  nextCursorFeedTime?: string | null | undefined;
  nextCursorItemId?: string | null | undefined;
}

/** 已选账号相关的订阅灵感摘要；理由不代表事实核验或输出形式约束。 */
export interface CreationInspirationSuggestion extends InspirationCreationSubscriptionItem {
  reason: string;
}

/**
 * 读取已选账号相关的本人订阅灵感，不生成、不收费、不保存采用事实。
 * @param payload 本次输入与账号版本，服务端合并有效画像，不在 URL 暴露创作要求。
 * @returns 有界候选，空结果可继续手动搜索全部来源。
 */
export function recommendCreationSubscriptions(payload: CreativeBriefPreviewPayload, signal?: AbortSignal) {
  return apiPostJson<CreationInspirationSuggestion[]>("/inspiration/creation/subscription/recommendations", payload, { signal });
}

/** 来源到真实发布账号的只读建议；内容形式是当前基础场景提示，不限制源媒体类型。 */
export interface CreationAccountSuggestion {
  accountId: string;
  platformKey: string;
  platformName: string;
  accountName: string | null;
  audienceSummary: string;
  contentTypes: string[];
  reasons: string[];
  attentionReasons: string[];
}

/**
 * 为一条明确订阅来源或热点读取账号建议，不保存 Brief、不切换账号、不投递。
 * @param query 空间与单一来源 ID，订阅和热点二选一。
 * @returns 有界账号建议；用户可跳过并继续手动搜索。
 */
export function recommendCreationAccounts(query: {
  workspaceId: string;
  channelItemId?: string;
  hotspotItemId?: string;
}) {
  return apiGet<CreationAccountSuggestion[]>("/inspiration/creation/account/recommendations", { query });
}

export interface InspirationCreationSubscriptionQuery {
  workspaceId: string;
  inspirationType?: string | undefined;
  platformId?: string | undefined;
  channelId?: string | undefined;
  keyword?: string;
  limit?: number;
  cursorFeedTime?: string | null | undefined;
  cursorItemId?: string | null | undefined;
}

/**
 * 分页读取明确空间内本人的订阅灵感摘要，不采集、不发散、不生成。
 * @param query 搜索及原页游标；不按目标创作形式限制来源类型。
 * @param signal 目录请求取消信号。
 * @returns 字符串条目 ID 与下一页定位，不代表正文已读取。
 */
export function listCreationSubscriptions(query: InspirationCreationSubscriptionQuery, signal?: AbortSignal) {
  return apiGet<InspirationCreationSubscriptionPage>("/inspiration/creation/subscription/page", {
    query: { ...query },
    signal,
  });
}

/** 热点目录只提供选用所需的无损身份和标题，不替代采用或来源读取。 */
export interface CreationHotspotItem extends CreationInspirationPreview {
  hotspotItemId: string;
  title: string;
  source: string;
}

/** 已选账号相关的公开热点摘要；推荐理由不是来源真实性或版权判定。 */
export interface CreationHotspotSuggestion extends CreationHotspotItem {
  reason: string;
}

/**
 * 读取账号画像相关的现有公开热点，不发散、不产生费用或采用事实。
 * @param payload 本次输入与账号版本；不接收客户端有效画像或资格证明。
 * @returns 有界建议；空结果仍可手动搜索热点。
 */
export function recommendCreationHotspots(payload: CreativeBriefPreviewPayload, signal?: AbortSignal) {
  return apiPostJson<CreationHotspotSuggestion[]>("/inspiration/creation/hotspot/recommendations", payload, { signal });
}

export interface CreationHotspotPage {
  items: CreationHotspotItem[];
  hasMore: boolean;
  nextOffset: number;
}

/** 核对旧深链的原热点身份；只读详情，不把路由文字视为来源事实。 */
export async function readCreationHotspot(itemId: string): Promise<CreationHotspotItem | null> {
  const detail = await getHotspotDetail({ itemId });
  const item = detail.item;
  if (!item || String(item.id ?? "") !== itemId) return null;
  return {
    hotspotItemId: itemId,
    title: String(item.displayTitle || item.title || "未命名热点"),
    source: String(item.platformName || item.channelName || "热点"),
  };
}

/**
 * 在创作来源选择器中查询已有热点，不采集、不发散、不生成。
 * @param query 搜索词、偏移和有界分页；来源媒体类型不限制成品形式。
 * @returns 可引用热点摘要及下页定位，不能据此认定原文已可读取。
 */
export async function listCreationHotspots(query: { keyword?: string; industryKey?: string; channelKey?: string; platformId?: string | undefined; offset?: number; limit?: number }) {
  const result = await getHotspots({
    keyword: query.keyword,
    industryKey: query.industryKey || undefined,
    channelKey: query.channelKey || undefined,
    platformId: query.platformId || undefined,
    followScope: "all",
    offset: query.offset ?? 0,
    limit: query.limit ?? 20,
  });
  return {
    items: (result.items ?? []).flatMap((item) => {
      const id = item.id;
      if (
        (typeof id !== "string" && (typeof id !== "number" || !Number.isSafeInteger(id))) ||
        !/^[1-9]\d*$/.test(String(id))
      ) return [];
      return [{
        hotspotItemId: String(id),
        title: String(item.displayTitle || item.title || "未命名热点"),
        source: [item.platformName, item.channelName].filter(Boolean).join(" · ") || "热点",
        summary: item.summary,
        coverUrl: item.imageUrl || item.coverEvidence?.coverUrl,
        platformLogoUrl: item.platformLogoUrl,
        publishedTime: item.publishedAt,
      }];
    }),
    hasMore: Boolean(result.pagination?.hasMore),
    nextOffset: result.pagination?.nextOffset ?? 0,
  } satisfies CreationHotspotPage;
}
