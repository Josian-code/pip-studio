<script setup lang="ts">
import type { PopoverTriggerProps } from "reka-ui";
import { PopoverTrigger } from "reka-ui";
import { withoutUndefinedProps } from "@/shared/lib/props";

const props = defineProps<PopoverTriggerProps>();
</script>

<template>
  <PopoverTrigger v-bind="withoutUndefinedProps(props as Record<string, unknown>)">
    <slot />
  </PopoverTrigger>
</template>
