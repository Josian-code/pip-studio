<script setup lang="ts">
import { AppButton, AppCard } from "@/shared/ui";
import type { PublishRequirements } from "../types";

interface PublishActionBarProps {
  isReadOnlyView?: boolean | undefined;
  publishRequirements: PublishRequirements;
  submitting?: boolean | undefined;
}

withDefaults(defineProps<PublishActionBarProps>(), {
  isReadOnlyView: false,
  submitting: false,
});

const emit = defineEmits<{
  back: [];
  "open-settings": [];
  submit: [];
}>();
</script>

<template>
  <AppCard class="page-panel publish-actions-card-vue" :bordered="false">
    <div class="page-actions publish-actions-vue">
      <AppButton v-if="!isReadOnlyView" class="publish-action-button-vue" size="large" @click="emit('back')">
        返回编辑
      </AppButton>
      <AppButton
        v-if="!isReadOnlyView"
        class="publish-action-button-vue"
        type="primary"
        size="large"
        :loading="submitting"
        :disabled="!publishRequirements.ready"
        @click="emit('submit')"
      >
        继续统一发布准备
      </AppButton>
      <AppButton v-if="!isReadOnlyView && !publishRequirements.ready" size="large" @click="emit('open-settings')">
        去补全当前公众号
      </AppButton>
      <AppButton
        v-if="isReadOnlyView"
        class="publish-action-button-vue publish-back-records-button-vue"
        type="primary"
        size="large"
        @click="emit('back')"
      >
        返回发布记录
      </AppButton>
    </div>
  </AppCard>
</template>
