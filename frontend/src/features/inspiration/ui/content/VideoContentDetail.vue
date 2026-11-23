<script setup lang="ts">
import { computed } from "vue";

import type { InspirationSubscriptionDetail } from "../../api";
import { requiresInspirationMediaStream } from "../../api/subscription.api";
import {
  disableEmbeddedMediaAutoplay,
  subscriptionContentHasMedia,
  subscriptionContentMediaUrls,
} from "../../lib/subscription-content-sanitizer";
import SubscriptionContentBody from "./SubscriptionContentBody.vue";
import SubscriptionContentStatus from "./SubscriptionContentStatus.vue";
import SubscriptionVideo from "./SubscriptionVideo.vue";
import { distinctVideoAssets } from "../../lib/x-video-renditions";

const props = withDefaults(defineProps<{
  bodyOnly?: boolean | undefined;
  detail: InspirationSubscriptionDetail;
}>(), {
  bodyOnly: false,
});
const embeddedMediaUrls = computed(
  () => new Set(subscriptionContentMediaUrls(props.detail.contentBody, props.detail.contentFormat))
);
const contentHasVideo = computed(() =>
  subscriptionContentHasMedia(props.detail.contentBody, props.detail.contentFormat, "video")
);
const streamedMediaUrls = computed(() => props.detail.media
  .filter((media) => media.playbackAvailable && requiresInspirationMediaStream(media))
  .flatMap((media) => [media.sourceUrl || "", media.playbackUrl || ""]).filter(Boolean));
const videoItems = computed(() =>
  props.detail.media
    .filter((item) => item.type === "video")
    .filter(
      (item) =>
        requiresInspirationMediaStream(item) || ![item.sourceUrl, item.playbackUrl]
          .map((value) => String(value || "").trim())
          .some((value) => value && embeddedMediaUrls.value.has(value))
    )
);
const playableVideoItems = computed(() =>
  distinctVideoAssets(videoItems.value.filter((video) => Boolean(playableVideoUrl(video))))
);
const showStandaloneVideoFallback = computed(() =>
  playableVideoItems.value.length === 0 && !contentHasVideo.value
);

function embeddedVideoUrl(video: InspirationSubscriptionDetail["media"][number]): string {
  if (!video.playbackAvailable || video.playbackMode !== "embed") return "";
  return disableEmbeddedMediaAutoplay(video.playbackUrl);
}

function playableVideoUrl(video: InspirationSubscriptionDetail["media"][number]): string {
  if (!video.playbackAvailable) return "";
  if (video.playbackMode === "direct") {
    return String(video.playbackUrl || video.sourceUrl || "").trim();
  }
  return embeddedVideoUrl(video);
}
</script>

<template>
  <SubscriptionContentStatus
    v-if="showStandaloneVideoFallback"
    class="inspiration-detail-video-fallback"
    message="该视频暂不支持站内播放，可通过查看原文访问来源页面。"
    :retryable="false"
    status="unavailable"
  />
  <section v-else class="inspiration-detail-video">
    <SubscriptionContentBody
      :content="detail.contentBody"
      :fallback="bodyOnly ? '' : detail.summary"
      :format="detail.contentFormat"
      :hide-inline-video-urls="streamedMediaUrls"
    />
    <div v-for="video in playableVideoItems" :key="video.mediaKey" class="inspiration-detail-video-player">
      <SubscriptionVideo
        v-if="video.playbackMode === 'direct'"
        :item-id="detail.itemId"
        :media="video"
        :poster="video.posterUrl || detail.coverSourceUrl"
        controls
        playsinline
      />
      <iframe
        v-else-if="embeddedVideoUrl(video)"
        :src="embeddedVideoUrl(video)"
        :title="video.title || detail.title"
        allow="accelerometer; autoplay; encrypted-media; gyroscope; picture-in-picture; web-share"
        allowfullscreen
        loading="eager"
        referrerpolicy="strict-origin-when-cross-origin"
      ></iframe>
    </div>
  </section>
</template>
