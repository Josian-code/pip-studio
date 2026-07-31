<script setup lang="ts">
import { computed } from "vue";

import type { InspirationSubscriptionDetail } from "../../api";
import ArticleContentDetail from "./ArticleContentDetail.vue";
import AudioContentDetail from "./AudioContentDetail.vue";
import ImageContentDetail from "./ImageContentDetail.vue";
import SocialContentDetail from "./SocialContentDetail.vue";
import VideoContentDetail from "./VideoContentDetail.vue";

const props = defineProps<{ detail: InspirationSubscriptionDetail }>();
const detailComponent = computed(() => ({
  article: ArticleContentDetail,
  audio: AudioContentDetail,
  image: ImageContentDetail,
  social: SocialContentDetail,
  video: VideoContentDetail,
}[props.detail.inspirationType] || ArticleContentDetail));
</script>

<template>
  <component :is="detailComponent" :detail="detail" />
</template>
