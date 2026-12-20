<script setup lang="ts">
import { computed } from "vue";
import { AlertCircle, Clock3 } from "lucide-vue-next";
import { useTaskFeedStore } from "../model/state/taskFeed.store";

const props = defineProps<{ itemId: unknown; commandId?: string | null | undefined }>();
const emit = defineEmits<{ open: [] }>();
const feed = useTaskFeedStore();
const reference = computed(() => feed.related(props.itemId, props.commandId));

function inspect() {
  if (!reference.value) return;
  emit("open");
  feed.showPanel(reference.value.jobId);
}
</script>

<template>
  <button
    v-if="reference"
    type="button"
    :title="reference.stageLabel"
    :aria-label="'查看任务，' + reference.stageLabel"
    class="inline-flex min-w-0 max-w-full items-center gap-1 text-xs hover:underline"
    :class="reference.bucket === 'attention' ? 'text-studio-amber' : 'text-studio-ai'"
    @click.stop="inspect"
    @keydown.stop
  >
    <component
      :is="reference.bucket === 'attention' ? AlertCircle : Clock3"
      class="size-3.5 shrink-0"
      aria-hidden="true"
    />
    <span class="truncate">{{ reference.stageLabel }}</span>
  </button>
</template>
