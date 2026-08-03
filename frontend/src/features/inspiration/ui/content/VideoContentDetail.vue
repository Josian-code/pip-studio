<script setup lang="ts">
import { computed } from "vue";
import { Video } from "lucide-vue-next";

import type { InspirationSubscriptionDetail } from "../../api";
import {
  disableEmbeddedMediaAutoplay,
  subscriptionContentHasMedia,
  subscriptionContentMediaUrls,
} from "../../lib/subscription-content-sanitizer";
import SubscriptionContentBody from "./SubscriptionContentBody.vue";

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
const videos = computed(() =>
  props.detail.media
    .filter((item) => item.type === "video")
    .filter(
      (item) =>
        ![item.sourceUrl, item.playbackUrl]
          .map((value) => String(value || "").trim())
          .some((value) => value && embeddedMediaUrls.value.has(value))
    )
);

function embeddedVideoUrl(video: InspirationSubscriptionDetail["media"][number]): string {
  if (!video.playbackAvailable || video.playbackMode !== "embed") return "";
  return disableEmbeddedMediaAutoplay(video.playbackUrl);
}
</script>

<template>
  <section class="inspiration-detail-video">
    <SubscriptionContentBody
      :content="detail.contentBody"
      :fallback="bodyOnly ? '' : detail.summary"
      :format="detail.contentFormat"
    />
    <div v-for="video in videos" :key="video.mediaKey" class="inspiration-detail-video-player">
      <video
        v-if="video.playbackAvailable && video.playbackMode === 'direct'"
        :src="video.playbackUrl || video.sourceUrl"
        :poster="video.posterUrl || detail.coverSourceUrl"
        controls
        playsinline
        preload="metadata"
      ></video>
      <iframe
        v-else-if="embeddedVideoUrl(video)"
        :src="embeddedVideoUrl(video)"
        :title="video.title || detail.title"
        allow="accelerometer; autoplay; encrypted-media; gyroscope; picture-in-picture; web-share"
        allowfullscreen
        loading="eager"
        referrerpolicy="strict-origin-when-cross-origin"
      ></iframe>
      <div v-else class="inspiration-detail-media-fallback">
        <img
          v-if="video.posterUrl || detail.coverSourceUrl"
          :src="video.posterUrl || detail.coverSourceUrl"
          :alt="detail.title"
          referrerpolicy="no-referrer"
        />
        <Video v-else aria-hidden="true" />
        <span>该视频暂不支持站内播放，可通过查看原文访问来源页面。</span>
      </div>
    </div>
    <div v-if="!videos.length && !contentHasVideo" class="inspiration-detail-media-fallback">
      <img v-if="detail.coverSourceUrl" :src="detail.coverSourceUrl" :alt="detail.title" referrerpolicy="no-referrer" />
      <Video v-else aria-hidden="true" />
      <span>该视频暂不支持站内播放，可通过查看原文访问来源页面。</span>
    </div>
  </section>
</template>
