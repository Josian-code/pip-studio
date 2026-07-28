<script setup lang="ts">
import type { DialogTriggerProps } from "reka-ui";
import { DialogTrigger } from "reka-ui";
import { withoutUndefinedProps } from "@/shared/lib/props";

const props = defineProps<DialogTriggerProps>();
</script>

<template>
  <DialogTrigger v-bind="withoutUndefinedProps(props as Record<string, unknown>)">
    <slot />
  </DialogTrigger>
</template>
