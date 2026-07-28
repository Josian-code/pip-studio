<script setup lang="ts">
import type { SelectValueProps } from "reka-ui";
import { SelectValue } from "reka-ui";
import { withoutUndefinedProps } from "@/shared/lib/props";

const props = defineProps<SelectValueProps>();
</script>

<template>
  <SelectValue v-bind="withoutUndefinedProps(props as Record<string, unknown>)">
    <slot />
  </SelectValue>
</template>
