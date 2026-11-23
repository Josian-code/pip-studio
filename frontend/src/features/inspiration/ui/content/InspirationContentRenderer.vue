<script setup lang="ts">
import { computed, onMounted } from "vue";

import type { InspirationSubscriptionDetail } from "../../api";
import { requiresInspirationMediaStream } from "../../api/subscription.api";
import { subscriptionContentMediaUrls } from "../../lib/subscription-content-sanitizer";
import { socialBody } from "../../lib/social-post";
import { useActiveMediaController } from "../../model/useActiveMediaController";
import ArticleContentDetail from "./ArticleContentDetail.vue";
import AudioContentDetail from "./AudioContentDetail.vue";
import ImageContentDetail from "./ImageContentDetail.vue";
import SocialContentDetail from "./SocialContentDetail.vue";
import SocialMediaGallery from "./SocialMediaGallery.vue";
import VideoContentDetail from "./VideoContentDetail.vue";
import SubscriptionContentBody from "./SubscriptionContentBody.vue";

const props = withDefaults(defineProps<{
  bodyOnly?: boolean | undefined;
  detail: InspirationSubscriptionDetail;
}>(), {
  bodyOnly: false,
});
const { deactivateAudio, deactivateVideo } = useActiveMediaController();
const detail = computed(() => {
  const body = socialBody(props.detail);
  return body === props.detail.contentBody ? props.detail : { ...props.detail, contentBody: body };
});

onMounted(() => {
  // 详情媒体只能由用户主动启动，打开详情时先终止列表中的悬浮预览和音频。
  deactivateVideo();
  deactivateAudio();
});
const detailComponent = computed(() => ({
  article: ArticleContentDetail,
  audio: AudioContentDetail,
  image: ImageContentDetail,
  social: SocialContentDetail,
  video: VideoContentDetail,
}[props.detail.inspirationType] || ArticleContentDetail));
const bodyOnlyUsesTypedMediaDetail = computed(() =>
  props.bodyOnly && (props.detail.inspirationType === "audio" || props.detail.inspirationType === "video")
);
const streamedMediaUrls = computed(() => props.detail.media
  .filter((media) => media.playbackAvailable && requiresInspirationMediaStream(media))
  .flatMap((media) => [media.sourceUrl || "", media.playbackUrl || ""]).filter(Boolean));
const bodyMediaExclusions = computed(() => {
  const urls = new Set(subscriptionContentMediaUrls(props.detail.contentBody, props.detail.contentFormat));
  const coverUrl = String(props.detail.coverSourceUrl || "").trim();
  if (coverUrl) urls.add(coverUrl);
  streamedMediaUrls.value.forEach((url) => urls.delete(url));
  return [...urls];
});
</script>

<template>
  <component
    v-if="bodyOnlyUsesTypedMediaDetail"
    :is="detailComponent"
    :detail="detail"
    :body-only="bodyOnly"
  />
  <template v-else-if="bodyOnly">
    <SubscriptionContentBody
      :content="detail.contentBody"
      :format="detail.contentFormat"
      :hide-inline-video-urls="streamedMediaUrls"
    />
    <SocialMediaGallery
      :item-id="detail.itemId"
      :excluded-urls="bodyMediaExclusions"
      :limit="0"
      :media="detail.media"
      mode="detail"
    />
  </template>
  <component v-else :is="detailComponent" :detail="detail" />
</template>
