<script setup lang="ts">
import { computed, onMounted } from "vue";

import type { InspirationSubscriptionDetail } from "../../api";
import { subscriptionContentMediaUrls } from "../../lib/subscription-content-sanitizer";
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
const bodyMediaExclusions = computed(() => {
  const urls = new Set(subscriptionContentMediaUrls(props.detail.contentBody, props.detail.contentFormat));
  const coverUrl = String(props.detail.coverSourceUrl || "").trim();
  if (coverUrl) urls.add(coverUrl);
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
    />
    <SocialMediaGallery
      :excluded-urls="bodyMediaExclusions"
      :limit="0"
      :media="detail.media"
      mode="detail"
    />
  </template>
  <component v-else :is="detailComponent" :detail="detail" />
</template>
