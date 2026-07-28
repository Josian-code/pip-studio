<script setup lang="ts">
import type { PopoverRootEmits, PopoverRootProps } from "reka-ui";
import { PopoverRoot, useForwardPropsEmits } from "reka-ui";
import { withoutUndefinedProps } from "@/shared/lib/props";

const props = defineProps<PopoverRootProps>();
const emits = defineEmits<PopoverRootEmits>();

const forwarded = useForwardPropsEmits(props, emits);
</script>

<template>
  <PopoverRoot v-bind="withoutUndefinedProps(forwarded as Record<string, unknown>)">
    <slot />
  </PopoverRoot>
</template>
