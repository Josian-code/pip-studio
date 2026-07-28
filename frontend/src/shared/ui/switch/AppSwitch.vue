<script setup lang="ts">
import { computed, useAttrs } from "vue";
import { cn } from "@/shared/lib/cn";

defineOptions({ name: "AppSwitch" });

const props = defineProps<{
  checked?: boolean | undefined;
  disabled?: boolean | undefined;
  size?: "small" | "default" | undefined;
}>();

const emit = defineEmits<{
  "update:checked": [value: boolean];
  change: [value: boolean];
}>();

const attrs = useAttrs();
const rootClass = computed(() =>
  cn(
    "relative inline-flex shrink-0 cursor-pointer items-center rounded-full border border-transparent transition",
    props.size === "small" ? "h-5 w-9" : "h-6 w-11",
    props.checked ? "bg-studio-primary" : "bg-studio-lineStrong",
    props.disabled && "cursor-not-allowed opacity-50",
    attrs.class as string
  )
);
const thumbClass = computed(() =>
  cn(
    "block rounded-full bg-white shadow-sm transition",
    props.size === "small" ? "size-4" : "size-5",
    props.checked ? (props.size === "small" ? "translate-x-4" : "translate-x-5") : "translate-x-0.5"
  )
);

function toggle() {
  if (props.disabled) return;
  const next = !props.checked;
  emit("update:checked", next);
  emit("change", next);
}
</script>

<template>
  <button
    v-bind="{ ...$attrs, class: undefined }"
    type="button"
    role="switch"
    :aria-checked="checked"
    :class="rootClass"
    @click="toggle"
  >
    <span :class="thumbClass"></span>
  </button>
</template>
