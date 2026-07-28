<script setup lang="ts">
import type { TooltipTriggerProps } from "reka-ui";
import { TooltipTrigger } from "reka-ui";
import { withoutUndefinedProps } from "@/shared/lib/props";

const props = defineProps<TooltipTriggerProps>();
</script>

<template>
  <TooltipTrigger v-bind="withoutUndefinedProps(props as Record<string, unknown>)">
    <slot />
  </TooltipTrigger>
</template>
