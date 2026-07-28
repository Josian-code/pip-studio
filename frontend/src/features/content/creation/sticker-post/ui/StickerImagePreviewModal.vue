<script setup lang="ts">
import { computed } from "vue";

import { AppImagePreviewModal } from "@/shared/ui";
import type { StickerImage } from "../types";

interface StickerImagePreviewModalProps {
  open?: boolean | undefined;
  target?: StickerImage | null | undefined;
}

const props = withDefaults(defineProps<StickerImagePreviewModalProps>(), {
  open: false,
  target: null,
});

const emit = defineEmits<{
  "update:open": [open: boolean];
}>();

const modalOpen = computed({
  get: () => props.open,
  set: (value) => emit("update:open", value),
});
</script>

<template>
  <AppImagePreviewModal
    v-model:open="modalOpen"
    :src="target?.url || ''"
    :alt="target?.title || '公众号贴图图片预览'"
    :title="target?.title || '公众号贴图图片预览'"
  />
</template>
