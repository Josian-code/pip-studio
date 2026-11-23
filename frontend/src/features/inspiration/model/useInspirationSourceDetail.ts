import { computed, onBeforeUnmount, ref, watch } from "vue";
import { ideaTypeLabel } from "@/entities/inspiration";
import { getInspirationSubscriptionDetail } from "../api/subscription.api";
import type { InspirationSubscriptionDetail } from "../api";
import type { CreationHotspotItem, InspirationCreationSubscriptionItem } from "../api/creation-subscription.api";
import { getHotspotDetail, getHotspotSourceDetail } from "../hotspot/api";
import type { HotspotDetail } from "../hotspot/api";

export type InspirationSourcePreview = CreationHotspotItem | InspirationCreationSubscriptionItem;
export interface InspirationSourceProps {
  workspaceId: string;
  source: { hotspotItemId?: string | null; channelItemId?: string | null; label?: string | null };
  preview?: InspirationSourcePreview | undefined;
}

export function useInspirationSourceDetail(props: InspirationSourceProps, showDetail = false) {
  const restored = ref<InspirationSourcePreview | null>(null);
  const preview = computed(() => props.preview || restored.value);
  const title = computed(() => preview.value?.title || props.source.label || "已选灵感");
  const sourceLabel = computed(() => {
    const item = preview.value;
    return item ? ("hotspotItemId" in item ? item.source
      : [item.channelName, ideaTypeLabel({ contentType: item.inspirationType })].filter(Boolean).join(" · "))
      : props.source.hotspotItemId ? "热榜灵感" : "订阅灵感";
  });
  const detail = ref<InspirationSubscriptionDetail | null>(null);
  const hotspot = ref<HotspotDetail | null>(null);
  const loading = ref(false);
  const error = ref("");
  const sourceId = ref("");
  const sourceOptions = computed(() => (hotspot.value?.channelOccurrences || [])
    .filter((item) => item.id != null)
    .map((item) => ({ value: String(item.id), label: [item.platformName, item.channelName].filter(Boolean).join(" · ") || "热点来源" })));
  let request = 0;

  async function load(showDetail = false, channelItemId = "") {
    const current = ++request;
    loading.value = true;
    error.value = "";
    detail.value = null;
    try {
      if (props.source.hotspotItemId) {
        const id = props.source.hotspotItemId;
        const value = hotspot.value || await getHotspotDetail({ itemId: id });
        if (current !== request) return;
        if (String(value.item.id) !== id) throw new Error("灵感身份不匹配，请重新选择");
        hotspot.value = value;
        restored.value = {
          hotspotItemId: id, title: value.item.displayTitle || value.item.title || title.value,
          source: [value.item.platformName, value.item.channelName].filter(Boolean).join(" · ") || "热榜",
          summary: value.item.summary, coverUrl: value.item.imageUrl || value.item.coverEvidence?.coverUrl,
          platformLogoUrl: value.item.platformLogoUrl, publishedTime: value.item.publishedAt,
        };
        if (showDetail) {
          sourceId.value = channelItemId || sourceOptions.value[0]?.value || "";
          if (sourceId.value) {
            const selected = sourceId.value;
            const content = await getHotspotSourceDetail({ hotspotItemId: id, channelItemId: selected });
            if (current !== request) return;
            if (String(content.itemId) !== selected) throw new Error("灵感来源不匹配，请重试");
            detail.value = content;
          }
        }
      } else if (props.source.channelItemId) {
        const value = await getInspirationSubscriptionDetail(props.source.channelItemId);
        if (current !== request) return;
        if (String(value.itemId) !== props.source.channelItemId) throw new Error("灵感身份不匹配，请重新选择");
        detail.value = value;
        restored.value = {
          itemId: props.source.channelItemId, title: value.title, channelName: value.channelName,
          inspirationType: value.inspirationType, summary: value.summary, coverUrl: value.coverSourceUrl,
          platformLogoUrl: value.platformLogoSourceUrl, publishedTime: value.publishedTime || value.feedTime,
        };
      }
    } catch (reason) {
      if (current === request) error.value = reason instanceof Error ? reason.message : "灵感详情读取失败";
    } finally {
      if (current === request) loading.value = false;
    }
  }
  watch(() => [props.workspaceId, props.source.hotspotItemId, props.source.channelItemId], () => {
    request++;
    detail.value = null;
    hotspot.value = null;
    restored.value = null;
    sourceId.value = "";
    error.value = "";
    loading.value = false;
    if (showDetail || !props.preview) void load(showDetail);
  }, { immediate: true });
  onBeforeUnmount(() => { request++; });

  return { preview, title, sourceLabel, detail, loading, error, sourceId, sourceOptions, load };
}
