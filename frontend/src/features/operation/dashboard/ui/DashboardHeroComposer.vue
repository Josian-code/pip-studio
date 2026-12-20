<script setup lang="ts">
import { ref, nextTick } from "vue";
import { AssistantChat, useAssistantStore } from "@/features/agent/assistant";

defineProps<{ promptSuggestions: { label: string; text: string }[] }>();
const assistant = useAssistantStore();
const keys = ["ideas", "trending", "drafts", "morning", "pending"];
const area = ref<HTMLElement>();
function insertSuggestion(text: string, index: number) {
  const value = assistant.active.draft;
  if (!value.trim()) {
    assistant.fill(text, keys[index]);
    return;
  }
  const el = area.value?.querySelector("textarea");
  const from = el?.selectionStart ?? value.length;
  const to = el?.selectionEnd ?? value.length;
  const joined = value.slice(0,from) + text + value.slice(to);
  if (joined.length > (el?.maxLength ?? 8000)) return;
  assistant.fill(joined);
  void nextTick(() => el?.setSelectionRange(from + text.length, from + text.length));
}
</script>

<template>
  <section class="creator-hero" :class="{ 'is-chatting': assistant.active.turns.length }">
    <div class="start-copy">
      <span class="kicker">PIP STUDIO</span>
      <h1>今天想创作什么？</h1>
    </div>
    <div ref="area" class="creator-chat-area">
      <AssistantChat home />
      <div class="prompt-suggestions" aria-label="提示词">
        <button v-for="(item,index) in promptSuggestions" :key="item.text" type="button"
          class="suggestion-pill" @click="insertSuggestion(item.text,index)">
          {{ item.label }}
        </button>
      </div>
    </div>
  </section>
</template>
