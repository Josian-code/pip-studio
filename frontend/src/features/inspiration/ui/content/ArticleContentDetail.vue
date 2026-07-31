<script setup lang="ts">
import { computed } from "vue";

import type { InspirationSubscriptionDetail } from "../../api";
import { subscriptionContentMediaUrls } from "../../lib/subscription-content-sanitizer";
import SocialMediaGallery from "./SocialMediaGallery.vue";
import SubscriptionContentBody from "./SubscriptionContentBody.vue";

const props = defineProps<{ detail: InspirationSubscriptionDetail }>();
const embeddedMediaUrls = computed(
  () => new Set(subscriptionContentMediaUrls(props.detail.contentBody, props.detail.contentFormat))
);
const mediaExclusions = computed(() => {
  const urls = new Set(embeddedMediaUrls.value);
  props.detail.media
    .filter((item) => item.type === "video" && item.playbackAvailable)
    .forEach((item) => {
      urls.delete(String(item.sourceUrl || "").trim());
      urls.delete(String(item.playbackUrl || "").trim());
    });
  return [...urls];
});
const hasPlayableVideo = computed(() =>
  props.detail.media.some((item) => item.type === "video" && item.playbackAvailable)
);
const showCover = computed(() => {
  const coverUrl = String(props.detail.coverSourceUrl || "").trim();
  return Boolean(coverUrl) && !embeddedMediaUrls.value.has(coverUrl);
});
</script>

<template>
  <article class="inspiration-detail-article">
    <img
      v-if="showCover"
      class="inspiration-detail-cover"
      :src="detail.coverSourceUrl"
      :alt="detail.title"
      referrerpolicy="no-referrer"
    />
    <SubscriptionContentBody
      :content="detail.contentBody"
      :fallback="detail.summary"
      :format="detail.contentFormat"
      :hide-inline-video="hasPlayableVideo"
      :show-empty="detail.media.length === 0"
    />
    <SocialMediaGallery
      :excluded-urls="mediaExclusions"
      :limit="0"
      :media="detail.media"
      mode="detail"
    />
  </article>
</template>
