<script setup lang="ts">
import type { SelectItemProps } from "reka-ui";
import type { HTMLAttributes } from "vue";
import { reactiveOmit } from "@vueuse/core";
import { Check } from "lucide-vue-next";
import { SelectItem, SelectItemIndicator, SelectItemText, useForwardProps } from "reka-ui";
import { cn } from "@/shared/lib/cn";
import { withoutUndefinedProps } from "@/shared/lib/props";

const props = defineProps<SelectItemProps & { class?: HTMLAttributes["class"] }>();

const delegatedProps = reactiveOmit(props, "class");

const forwardedProps = useForwardProps(delegatedProps);
</script>

<template>
  <SelectItem
    :value="props.value"
    v-bind="withoutUndefinedProps(forwardedProps as Record<string, unknown>)"
    :class="
      cn(
        'relative flex min-h-9 w-full cursor-default select-none items-center rounded-studioSm py-1.5 pl-2 pr-8 text-sm leading-5 outline-none ring-0 ring-offset-0 shadow-none',
        'focus:bg-[var(--studio-shell-popover-hover-bg)] focus:text-studio-text focus:outline-none focus:ring-0 focus:ring-offset-0 focus:shadow-none',
        'focus-visible:outline-none focus-visible:ring-0 focus-visible:ring-offset-0 focus-visible:shadow-none',
        'data-[highlighted]:bg-[var(--studio-shell-popover-hover-bg)] data-[highlighted]:text-studio-text data-[highlighted]:outline-none data-[highlighted]:ring-0 data-[highlighted]:ring-offset-0 data-[highlighted]:shadow-none',
        'data-[disabled]:pointer-events-none data-[disabled]:opacity-50',
        props.class
      )
    "
  >
    <span class="absolute right-2 flex h-3.5 w-3.5 items-center justify-center">
      <SelectItemIndicator>
        <Check class="h-4 w-4" />
      </SelectItemIndicator>
    </span>

    <SelectItemText>
      <slot />
    </SelectItemText>
  </SelectItem>
</template>
