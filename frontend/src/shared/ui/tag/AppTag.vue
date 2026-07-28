<script setup lang="ts">
import { computed, useAttrs } from "vue";
import { cn } from "@/shared/lib/cn";

defineOptions({ name: "AppTag" });

const props = defineProps<{
  color?: string | undefined;
}>();

const attrs = useAttrs();
const tagClass = computed(() =>
  cn(
    "inline-flex h-6 items-center rounded-studioPill border px-2 text-xs font-medium",
    props.color === "blue" && "border-blue-200 bg-blue-50 text-studio-blue",
    props.color === "green" && "border-green-200 bg-green-50 text-studio-success",
    props.color === "orange" && "border-amber-200 bg-amber-50 text-studio-amber",
    props.color === "purple" && "border-violet-200 bg-violet-50 text-violet-700",
    !props.color && "border-studio-line bg-studio-muted text-studio-secondary",
    attrs.class as string
  )
);
</script>

<template>
  <span v-bind="{ ...$attrs, class: undefined }" :class="tagClass">
    <slot />
  </span>
</template>
