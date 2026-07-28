<script setup lang="ts">
import { inject } from "vue";
import { appMessage as message } from "@/shared/lib/notification";

import AiReducerPageView from "./AiReducerPageView.vue";
import { useAiReducerRuntime } from "./model/runtime/useAiReducerRuntime";

const refreshShellSession = inject("refreshShellSession", async () => {});

const { aiTasteModeOptions, drafts, isReducing, load, openDraft, reduceDraftAi, state } = useAiReducerRuntime({
  refreshShellSession,
  notify: message,
});
</script>

<template>
  <AiReducerPageView
    :ai-taste-mode-options="aiTasteModeOptions"
    :drafts="drafts"
    :is-reducing="isReducing"
    :state="state"
    @load="load"
    @open-draft="openDraft"
    @reduce-draft-ai="reduceDraftAi"
    @update-ai-taste-mode="state.aiTasteMode = $event"
  />
</template>
