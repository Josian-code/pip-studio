<script setup lang="ts">
import { computed } from "vue";
import { Video } from "lucide-vue-next";

import type { InspirationSubscriptionDetail } from "../../api";

const props = defineProps<{ detail: InspirationSubscriptionDetail }>();
const video = computed(() => props.detail.media.find((item) => item.type === "video"));
</script>

<template>
  <section class="inspiration-detail-video">
    <video
      v-if="video?.playbackAvailable && video.playbackMode === 'direct'"
      :src="video.playbackUrl || video.sourceUrl"
      :poster="video.posterUrl || detail.coverSourceUrl"
      controls
      playsinline
      preload="metadata"
    ></video>
    <iframe
      v-else-if="video?.playbackAvailable && video.playbackMode === 'embed'"
      :src="video.playbackUrl"
      :title="video.title || detail.title"
      allow="autoplay; encrypted-media; picture-in-picture"
      allowfullscreen
      sandbox="allow-scripts allow-same-origin allow-presentation"
      referrerpolicy="strict-origin-when-cross-origin"
    ></iframe>
    <div v-else class="inspiration-detail-media-fallback">
      <img
        v-if="video?.posterUrl || detail.coverSourceUrl"
        :src="video?.posterUrl || detail.coverSourceUrl"
        :alt="detail.title"
        referrerpolicy="no-referrer"
      />
      <Video v-else aria-hidden="true" />
      <span>该来源暂不支持站内播放，可通过查看原文访问来源页面。</span>
    </div>
    <p v-if="detail.summary">{{ detail.summary }}</p>
  </section>
</template>
