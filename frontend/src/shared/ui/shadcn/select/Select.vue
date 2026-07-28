<script setup lang="ts">
import type { SelectRootEmits, SelectRootProps } from "reka-ui";
import { SelectRoot, useForwardPropsEmits } from "reka-ui";
import { withoutUndefinedProps } from "@/shared/lib/props";

const props = defineProps<SelectRootProps>();
const emits = defineEmits<SelectRootEmits>();

const forwarded = useForwardPropsEmits(props, emits);
</script>

<template>
  <SelectRoot v-bind="withoutUndefinedProps(forwarded as Record<string, unknown>)">
    <slot />
  </SelectRoot>
</template>
