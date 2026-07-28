<script setup lang="ts">
import type { SelectItemTextProps } from "reka-ui";
import { SelectItemText } from "reka-ui";
import { withoutUndefinedProps } from "@/shared/lib/props";

const props = defineProps<SelectItemTextProps>();
</script>

<template>
  <SelectItemText v-bind="withoutUndefinedProps(props as Record<string, unknown>)">
    <slot />
  </SelectItemText>
</template>
