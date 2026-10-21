<script setup lang="ts">
import { computed, ref } from "vue";
import { X } from "lucide-vue-next";
import { AppAutoComplete, AppTag } from "@/shared/ui";
import { ACCOUNT_PROFILE_OPTIONS } from "../config/account-profile-options";

const props = defineProps<{ value: string; disabled?: boolean }>();
const emit = defineEmits<{ "update:value": [value: string] }>();
const draft = ref("");
const error = ref("");
const topics = computed(() => props.value.split(/\r?\n/u).map((value) => value.trim()).filter(Boolean));
const options = ACCOUNT_PROFILE_OPTIONS.topics.map((value) => ({ label: value, value }));

function add() {
  if (props.disabled) return;
  const value = draft.value.trim();
  if (!value) return;
  error.value = "";
  if (value.length > 160 || (!topics.value.includes(value) && topics.value.length >= 50)) {
    error.value = "最多 50 个关键词，每个不超过 160 字";
    return;
  }
  if (!topics.value.includes(value)) emit("update:value", [...topics.value, value].join("\n"));
  draft.value = "";
}
function onEnter(event: KeyboardEvent) {
  if (event.isComposing) return;
  event.preventDefault();
  add();
}
function remove(index: number) {
  if (!props.disabled) emit("update:value", topics.value.filter((_, position) => position !== index).join("\n"));
}
</script>

<template>
  <div class="space-y-2">
    <AppAutoComplete v-model:value="draft" :options="options" :disabled="disabled" :maxlength="160"
      aria-label="关注主题" placeholder="填写具体主题，如幼小衔接、家庭阅读，回车确认"
      @change="add" @keydown.enter="onEnter" />
    <div v-if="topics.length" class="flex flex-wrap gap-2">
      <AppTag v-for="(topic, index) in topics" :key="index" class="h-auto min-h-6 max-w-full gap-1 py-1">
        <span class="whitespace-pre-wrap break-words">{{ topic }}</span>
        <button type="button" :aria-label="`移除主题 ${topic}`" :disabled="disabled" class="inline-flex shrink-0" @click="remove(index)">
          <X :size="12" />
        </button>
      </AppTag>
    </div>
    <p v-if="error" role="alert" class="text-[12px] text-studio-red">{{ error }}</p>
  </div>
</template>
