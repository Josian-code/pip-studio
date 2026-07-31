<script setup lang="ts">
import { computed, ref } from "vue";
import { Image as ImageIcon } from "lucide-vue-next";

import { AppImagePreviewModal } from "@/shared/ui";
import type { InspirationSubscriptionDetail } from "../../api";
import { subscriptionContentMediaUrls } from "../../lib/subscription-content-sanitizer";
import SubscriptionContentBody from "./SubscriptionContentBody.vue";

const props = defineProps<{ detail: InspirationSubscriptionDetail }>();
const previewUrl = ref("");
const previewOpen = computed({
  get: () => Boolean(previewUrl.value),
  set: (open: boolean) => {
    if (!open) previewUrl.value = "";
  },
});
const embeddedMediaUrls = computed(
  () => new Set(subscriptionContentMediaUrls(props.detail.contentBody, props.detail.contentFormat))
);
const images = computed(() => props.detail.media.filter((item) => item.type === "image"));
const additionalImages = computed(() =>
  images.value.filter((item) => {
    const sourceUrl = String(item.sourceUrl || "").trim();
    return !sourceUrl || !embeddedMediaUrls.value.has(sourceUrl);
  })
);
</script>

<template>
  <section class="inspiration-detail-image-content">
    <SubscriptionContentBody
      :content="detail.contentBody"
      :fallback="detail.summary"
      :format="detail.contentFormat"
      :show-empty="!images.length"
    />
    <div v-if="additionalImages.length" class="inspiration-detail-images">
      <button
        v-for="image in additionalImages"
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
    </div>
  </section>

  <AppImagePreviewModal v-model:open="previewOpen" :src="previewUrl" :title="detail.title" />
</template>
