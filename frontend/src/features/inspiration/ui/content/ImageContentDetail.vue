<script setup lang="ts">
import { computed, ref } from "vue";
import { Image as ImageIcon } from "lucide-vue-next";

import { AppImagePreviewModal } from "@/shared/ui";
import type { InspirationSubscriptionDetail } from "../../api";

const props = defineProps<{ detail: InspirationSubscriptionDetail }>();
const previewUrl = ref("");
const previewOpen = computed({
  get: () => Boolean(previewUrl.value),
  set: (open: boolean) => {
    if (!open) previewUrl.value = "";
  },
});
const images = computed(() => props.detail.media.filter((item) => item.type === "image"));
</script>

<template>
  <section class="inspiration-detail-images">
    <button
      v-for="image in images"
      :key="image.mediaKey"
      type="button"
      @click="previewUrl = image.sourceUrl || ''"
    >
      <img
        v-if="image.sourceUrl"
        :src="image.sourceUrl"
        :alt="image.title || detail.title"
        loading="lazy"
        referrerpolicy="no-referrer"
      />
      <ImageIcon v-else aria-hidden="true" />
    </button>
    <p v-if="!images.length">该条目暂时没有可展示图片。</p>
  </section>

  <AppImagePreviewModal
    v-model:open="previewOpen"
    :src="previewUrl"
    :title="detail.title"
  />
</template>
