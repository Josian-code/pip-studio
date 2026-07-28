<script setup lang="ts">
import { onBeforeUnmount, watch } from "vue";
import { PanelRight, Send, Sparkles, X } from "lucide-vue-next";

import { useAssistantChatRuntime } from "@/features/agent/assistant";
import { AppButton, AppInput, AppTooltip } from "@/shared/ui";

interface AppAssistantPanelProps {
  open?: boolean | undefined;
}

const props = withDefaults(defineProps<AppAssistantPanelProps>(), {
  open: false,
});

const emit = defineEmits<{
  "update:open": [open: boolean];
}>();

const {
  assistantBodyRef,
  assistantStreaming,
  commandText,
  conversation,
  dispose,
  hasConversation,
  loadAssistantHistory,
  sendCommand,
} = useAssistantChatRuntime();

watch(
  () => props.open,
  (open) => {
    if (open) {
      loadAssistantHistory();
    }
  },
  { immediate: true }
);

onBeforeUnmount(dispose);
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

    <div ref="assistantBodyRef" class="studio-ai-assistant-body" :class="{ 'has-conversation': hasConversation }">
      <div v-if="!hasConversation" class="studio-ai-assistant-empty">
        <Sparkles />
        <strong>今天想完成什么？</strong>
        <span>我在这里协助你处理创作、账号和运营任务。</span>
      </div>

      <div v-else class="studio-ai-assistant-thread" aria-live="polite">
        <article v-for="turn in conversation" :key="turn.id" class="studio-ai-assistant-turn">
          <p class="studio-ai-assistant-user">{{ turn.text }}</p>
          <div class="studio-ai-assistant-reply">
            <p v-if="turn.assistantText">{{ turn.assistantText }}</p>
            <p v-else-if="turn.error" class="studio-ai-assistant-error">{{ turn.error }}</p>
            <p v-else class="studio-ai-assistant-status">
              {{ turn.statusMessages[turn.statusMessages.length - 1] || "正在理解你的意图" }}
            </p>
            <div v-if="turn.cards.length" class="studio-ai-assistant-cards">
              <section v-for="(card, index) in turn.cards" :key="`${turn.id}-card-${index}`">
                <strong>{{ card.title || "建议" }}</strong>
                <span>{{ card.desc || card["body"] || "已生成一条业务建议。" }}</span>
              </section>
            </div>
          </div>
        </article>
      </div>
    </div>

    <form class="studio-ai-assistant-input" @submit.prevent="sendCommand()">
      <AppInput
        v-model:value="commandText"
        aria-label="AI助手输入"
        placeholder="需要什么帮助？"
        :disabled="assistantStreaming"
      />
      <AppButton
        type="text"
        size="icon"
        html-type="submit"
        aria-label="发送"
        :disabled="assistantStreaming || !commandText.trim()"
      >
        <Send />
      </AppButton>
    </form>
  </aside>
</template>
