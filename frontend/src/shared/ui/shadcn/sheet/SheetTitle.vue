<script setup lang="ts">
import type { DialogTitleProps } from "reka-ui";
import type { HTMLAttributes } from "vue";
import { reactiveOmit } from "@vueuse/core";
import { DialogTitle } from "reka-ui";
import { cn } from "@/shared/lib/cn";
import { withoutUndefinedProps } from "@/shared/lib/props";

const props = defineProps<DialogTitleProps & { class?: HTMLAttributes["class"] }>();

const delegatedProps = reactiveOmit(props, "class");
</script>

<template>
  <DialogTitle
    :class="cn('text-[18px] font-semibold leading-[26px] text-studio-text', props.class)"
    v-bind="withoutUndefinedProps(delegatedProps as Record<string, unknown>)"
  >
    <slot />
  </DialogTitle>
</template>
