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
import { distinctVideoAssets, videoAspectRatio, xVideoRenditions } from "../../lib/x-video-renditions";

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
const playableVideoGroups = computed(() => {
  const playable = videoItems.value.filter((video) => Boolean(playableVideoUrl(video)));
  return distinctVideoAssets(playable).map((video) => {
    const renditions = xVideoRenditions(video, playable).map((option) => option.media);
    return { media: renditions[0] || video, renditions };
  });
});
const showStandaloneVideoFallback = computed(() =>
  playableVideoGroups.value.length === 0 && !contentHasVideo.value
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
    <div v-for="group in playableVideoGroups" :key="group.media.mediaKey" class="inspiration-detail-video-player"
      :style="{ '--video-ratio': videoAspectRatio(group.media) }">
      <SubscriptionVideo
        v-if="group.media.playbackMode === 'direct'"
        :item-id="detail.itemId"
        :media="group.media"
        :renditions="group.renditions"
        :poster="group.media.posterUrl || detail.coverSourceUrl"
        controls
        playsinline
      />
      <iframe
        v-else-if="embeddedVideoUrl(group.media)"
        :src="embeddedVideoUrl(group.media)"
        :title="group.media.title || detail.title"
        allow="accelerometer; autoplay; encrypted-media; gyroscope; picture-in-picture; web-share"
        allowfullscreen
        loading="eager"
        referrerpolicy="strict-origin-when-cross-origin"
      ></iframe>
    </div>
  </section>
</template>
