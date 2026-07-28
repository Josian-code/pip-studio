<script setup lang="ts">
import { AppButton, AppCard } from "@/shared/ui";

interface WriterNextStepCardProps {
  loading?: boolean | undefined;
}

withDefaults(defineProps<WriterNextStepCardProps>(), {
  loading: false,
});

const emit = defineEmits<{
  publish: [];
}>();
</script>

<template>
  <AppCard class="page-panel writer-next-step-card" :bordered="false">
    <AppButton type="primary" size="large" :loading="loading" @click="emit('publish')">
      下一步：确认标题与封面
    </AppButton>
  </AppCard>
</template>

<style scoped src="../styles/WriterNextStepCard.css"></style>
