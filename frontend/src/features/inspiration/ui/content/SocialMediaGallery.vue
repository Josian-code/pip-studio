<script setup lang="ts">
import { computed, ref } from "vue";
import { Image as ImageIcon, Play } from "lucide-vue-next";

import { AppImagePreviewModal } from "@/shared/ui";
import type { InspirationMedia } from "../../api";

const props = withDefaults(defineProps<{
  media?: InspirationMedia[] | undefined;
}>(), { media: () => [] });
const emit = defineEmits<{ select: [media: InspirationMedia] }>();

const previewUrl = ref("");
const previewOpen = computed({
  get: () => Boolean(previewUrl.value),
  set: (open: boolean) => {
    if (!open) previewUrl.value = "";
  },
});
const images = computed(() => props.media.filter((item) => item.type === "image").slice(0, 4));
const videos = computed(() => props.media.filter((item) => item.type === "video").slice(0, 1));
const visible = computed(() => [...images.value, ...videos.value].slice(0, 4));

function selectMedia(media: InspirationMedia) {
  if (media.type === "image") {
    previewUrl.value = media.sourceUrl || "";
    return;
  }
  emit("select", media);
}
</script>

<template>
  <div v-if="visible.length" class="inspiration-social-gallery" :class="`count-${visible.length}`">
    <button
      v-for="mediaItem in visible"
      :key="mediaItem.mediaKey"
      type="button"
      :aria-label="mediaItem.type === 'image' ? '查看图片' : '打开视频详情'"
      @click.stop="selectMedia(mediaItem)"
    >
      <img
        v-if="mediaItem.sourceUrl || mediaItem.posterUrl"
        :src="mediaItem.type === 'image' ? mediaItem.sourceUrl : mediaItem.posterUrl"
        :alt="mediaItem.title || '订阅媒体'"
        loading="lazy"
        referrerpolicy="no-referrer"
      />
      <ImageIcon v-else aria-hidden="true" />
      <span v-if="mediaItem.type === 'video'"><Play aria-hidden="true" /></span>
    </button>
  </div>

  <AppImagePreviewModal
    v-model:open="previewOpen"
    :src="previewUrl"
    title="图片详情"
  />
</template>
