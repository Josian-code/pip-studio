<script setup lang="ts">
import { PanelRight, Sparkles, X } from "lucide-vue-next";

import { AssistantChat } from "@/features/agent/assistant";
import { AppButton, AppTooltip } from "@/shared/ui";

interface AppAssistantPanelProps {
  open?: boolean | undefined;
}

const props = withDefaults(defineProps<AppAssistantPanelProps>(), {
  open: false,
});

const emit = defineEmits<{
  "update:open": [open: boolean];
}>();

</script>

<template>
  <AppTooltip v-if="!open" title="打开 AI 助手" placement="left">
    <AppButton
      type="text"
      size="icon"
      class="studio-ai-assistant-entry"
      aria-label="打开AI助手"
      @click="emit('update:open', true)"
    >
      <Sparkles />
    </AppButton>
  </AppTooltip>

  <aside v-else class="studio-ai-assistant-panel" aria-label="AI助手">
    <div class="studio-ai-assistant-head">
      <AppButton
        type="text"
        size="icon"
        class="studio-ai-assistant-collapse"
        aria-label="收起AI助手"
        @click="emit('update:open', false)"
      >
        <PanelRight />
      </AppButton>
      <strong>AI助手</strong>
      <AppButton
        type="text"
        size="icon"
        class="studio-ai-assistant-close"
        aria-label="关闭AI助手"
        @click="emit('update:open', false)"
      >
        <X />
      </AppButton>
    </div>

    <AssistantChat />
  </aside>
</template>
