<script setup lang="ts">
import { computed, useAttrs } from "vue";
import { Textarea as ShadcnTextarea } from "@/shared/ui/shadcn/textarea";
import { cn } from "@/shared/lib/cn";

defineOptions({ name: "AppTextarea", inheritAttrs: false });

const props = withDefaults(
  defineProps<{
    disabled?: boolean | undefined;
    placeholder?: string | undefined;
    rows?: number | undefined;
    value?: string | number | null | undefined;
  }>(),
  {
    rows: 4,
  }
);

const emit = defineEmits<{
  "update:value": [value: string];
  change: [event: Event];
  input: [event: Event];
}>();

const attrs = useAttrs();
const textareaClass = computed(() => cn("resize-y", attrs.class as string));

function handleInput(event: Event) {
  emit("update:value", (event.target as HTMLTextAreaElement).value);
  emit("input", event);
}
</script>

<template>
  <ShadcnTextarea
    v-bind="{ ...$attrs, class: undefined }"
    :class="textareaClass"
    :model-value="value ?? ''"
    :rows="rows"
    :placeholder="placeholder"
    :disabled="disabled"
    @input="handleInput"
    @change="emit('change', $event)"
  />
</template>
