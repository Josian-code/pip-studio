<script setup lang="ts">
import { Send } from "lucide-vue-next";

import { AppButton, AppCard } from "@/shared/ui";

interface StickerEditorSubmitCardProps {
  disabled?: boolean | undefined;
  loading?: boolean | undefined;
}

withDefaults(defineProps<StickerEditorSubmitCardProps>(), {
  disabled: false,
  loading: false,
});

const emit = defineEmits<{
  submit: [];
}>();
</script>

<template>
  <AppCard class="page-panel sticker-editor-submit-card" :bordered="false">
    <AppButton type="primary" size="large" :disabled="disabled" :loading="loading" @click="emit('submit')">
      <Send />
      发布到公众号草稿箱
    </AppButton>
  </AppCard>
</template>
