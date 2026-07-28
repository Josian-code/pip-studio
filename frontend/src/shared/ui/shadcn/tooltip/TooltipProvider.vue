<script setup lang="ts">
import type { TooltipProviderProps } from "reka-ui";
import { TooltipProvider } from "reka-ui";
import { withoutUndefinedProps } from "@/shared/lib/props";

const props = defineProps<TooltipProviderProps>();
</script>

<template>
  <TooltipProvider v-bind="withoutUndefinedProps(props as Record<string, unknown>)">
    <slot />
  </TooltipProvider>
</template>
