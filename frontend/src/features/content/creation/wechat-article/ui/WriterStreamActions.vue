<script setup lang="ts">
import { AppButton } from "@/shared/ui";

interface WriterStreamActionsProps {
  active?: boolean | undefined;
  hasTask?: boolean | undefined;
  completed?: boolean | undefined;
}

withDefaults(defineProps<WriterStreamActionsProps>(), {
  active: false,
  hasTask: false,
  completed: false,
});

const emit = defineEmits<{
  back: [];
  cancel: [];
  "open-task": [];
}>();
</script>

<template>
  <div v-if="!active && !hasTask && !completed" class="page-toolbar-row page-toolbar-row-right">
    <div class="page-actions">
      <AppButton size="large" @click="emit('back')">返回重新选择</AppButton>
    </div>
  </div>
</template>
