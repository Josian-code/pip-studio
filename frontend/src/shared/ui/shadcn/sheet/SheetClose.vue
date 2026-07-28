<script setup lang="ts">
import type { DialogCloseProps } from "reka-ui";
import { DialogClose } from "reka-ui";
import { withoutUndefinedProps } from "@/shared/lib/props";

const props = defineProps<DialogCloseProps>();
</script>

<template>
  <DialogClose v-bind="withoutUndefinedProps(props as Record<string, unknown>)">
    <slot />
  </DialogClose>
</template>
