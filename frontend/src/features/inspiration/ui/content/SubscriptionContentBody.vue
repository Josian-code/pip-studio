<script setup lang="ts">
import { computed, ref } from "vue";

import { AppEmpty, AppImagePreviewModal } from "@/shared/ui";
import type { InspirationSubscriptionDetail } from "../../api";
import {
  renderSubscriptionContentHtml,
  resolveSubscriptionContentFormat,
} from "../../lib/subscription-content-sanitizer";

const props = withDefaults(
  defineProps<{
    content?: string | undefined;
    emptyDescription?: string | undefined;
    fallback?: string | undefined;
    format?: InspirationSubscriptionDetail["contentFormat"] | undefined;
    hideInlineVideo?: boolean | undefined;
    hideInlineVideoUrls?: string[] | undefined;
    showEmpty?: boolean | undefined;
  }>(),
  {
    content: "",
    emptyDescription: "该来源暂未提供可阅读正文",
    fallback: "",
    format: "text",
    hideInlineVideo: false,
    hideInlineVideoUrls: () => [],
    showEmpty: false,
  }
);

const previewUrl = ref("");
const previewOpen = computed({
  get: () => Boolean(previewUrl.value),
  set: (open: boolean) => {
    if (!open) previewUrl.value = "";
  },
});
const richHtml = computed(() => {
  const html = renderSubscriptionContentHtml(props.content, props.format);
  if (!html || !props.hideInlineVideo && !props.hideInlineVideoUrls.length) return html;
  const parsed = new DOMParser().parseFromString(html, "text/html");
  parsed.body.querySelectorAll("video").forEach((video) => {
    const sources = [video, ...video.querySelectorAll("source")];
    if (props.hideInlineVideo || sources.some((source) => props.hideInlineVideoUrls.includes(source.getAttribute("src") || ""))) {
      video.remove();
    }
  });
  return parsed.body.innerHTML;
});
const resolvedFormat = computed(() => resolveSubscriptionContentFormat(props.content, props.format));
const plainText = computed(() => {
  if (resolvedFormat.value === "text" && props.content) return props.content;
  return props.fallback || "";
});

function handleContentClick(event: MouseEvent) {
  const target = event.target;
  if (!(target instanceof HTMLImageElement) || (!target.currentSrc && !target.src)) return;
  event.preventDefault();
  previewUrl.value = target.currentSrc || target.src;
}
</script>

<template>
  <div
    v-if="richHtml"
    class="inspiration-detail-body inspiration-reader-html"
    @click="handleContentClick"
    v-html="richHtml"
  ></div>
  <div v-else-if="plainText" class="inspiration-detail-body inspiration-reader-text">
    {{ plainText }}
  </div>
  <AppEmpty v-else-if="showEmpty" :description="emptyDescription" />

  <AppImagePreviewModal v-model:open="previewOpen" :src="previewUrl" title="图片详情" />
</template>
