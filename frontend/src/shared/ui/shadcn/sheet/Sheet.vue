<script setup lang="ts">
import type { DialogRootEmits, DialogRootProps } from "reka-ui";
import { DialogRoot, useForwardPropsEmits } from "reka-ui";
import { withoutUndefinedProps } from "@/shared/lib/props";

const props = defineProps<DialogRootProps>();
const emits = defineEmits<DialogRootEmits>();

const forwarded = useForwardPropsEmits(props, emits);
</script>

<template>
  <DialogRoot v-bind="withoutUndefinedProps(forwarded as Record<string, unknown>)">
    <slot />
  </DialogRoot>
</template>
