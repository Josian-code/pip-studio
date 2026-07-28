<script setup lang="ts">
import { computed } from "vue";
import { cn } from "@/shared/lib/cn";

const props = withDefaults(
  defineProps<{
    tone?: "neutral" | "success" | "warning" | "danger" | "ai" | "wechat" | undefined;
    class?: string | undefined;
  }>(),
  {
    tone: "neutral",
  }
);

const badgeClass = computed(() =>
  cn(
    "inline-flex h-6 items-center rounded-studioPill px-2.5 text-xs font-medium",
    props.tone === "neutral" && "bg-studio-muted text-studio-secondary",
    props.tone === "success" && "bg-green-50 text-studio-success",
    props.tone === "warning" && "bg-amber-50 text-studio-amber",
    props.tone === "danger" && "bg-red-50 text-studio-red",
    props.tone === "ai" && "bg-indigo-50 text-studio-ai",
    props.tone === "wechat" && "bg-green-50 text-studio-wechat",
    props.class
  )
);
</script>

<template>
  <span :class="badgeClass">
    <slot />
  </span>
</template>
