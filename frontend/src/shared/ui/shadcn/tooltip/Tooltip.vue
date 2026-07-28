<script setup lang="ts">
import type { TooltipRootEmits, TooltipRootProps } from "reka-ui";
import { TooltipRoot, useForwardPropsEmits } from "reka-ui";
import { withoutUndefinedProps } from "@/shared/lib/props";

const props = defineProps<TooltipRootProps>();
const emits = defineEmits<TooltipRootEmits>();

const forwarded = useForwardPropsEmits(props, emits);
</script>

<template>
  <TooltipRoot v-bind="withoutUndefinedProps(forwarded as Record<string, unknown>)">
    <slot />
  </TooltipRoot>
</template>
