<script setup lang="ts">
import { AppButton, AppCard } from "@/shared/ui";

interface StickerSubmitCardProps {
  loading?: boolean | undefined;
  label?: string | undefined;
}

withDefaults(defineProps<StickerSubmitCardProps>(), {
  loading: false,
  label: "开始生成",
});

const emit = defineEmits<{
  submit: [];
}>();
</script>

<template>
  <AppCard class="page-panel sticker-submit-card" :bordered="false">
    <AppButton type="primary" size="large" :loading="loading" @click="emit('submit')">{{ label }}</AppButton>
  </AppCard>
</template>
