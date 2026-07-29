<script setup lang="ts">
import type { Component } from "vue";
import {
  ContextMenuContent,
  ContextMenuItem,
  ContextMenuPortal,
  ContextMenuRoot,
  ContextMenuSeparator,
  ContextMenuTrigger,
} from "reka-ui";

import { cn } from "@/shared/lib/cn";

defineOptions({ name: "AppContextMenu" });

export interface AppContextMenuOption {
  danger?: boolean | undefined;
  disabled?: boolean | undefined;
  icon?: Component | undefined;
  key: string;
  label: string;
  separated?: boolean | undefined;
}

const props = withDefaults(
  defineProps<{
    contentClass?: string | undefined;
    items: AppContextMenuOption[];
  }>(),
  {
    contentClass: "",
  }
);

const emit = defineEmits<{
  select: [key: string];
}>();

function itemClass(item: AppContextMenuOption) {
  return cn(
    "flex h-9 cursor-default select-none items-center gap-2 rounded-md px-2.5 text-[14px] leading-5 outline-none",
    "text-studio-text data-[highlighted]:bg-[var(--studio-shell-popover-hover-bg)] data-[highlighted]:outline-none",
    "data-[disabled]:pointer-events-none data-[disabled]:opacity-45",
    item.danger && "text-studio-red"
  );
}
</script>

<template>
  <ContextMenuRoot>
    <ContextMenuTrigger as-child>
      <slot />
    </ContextMenuTrigger>
    <ContextMenuPortal>
      <ContextMenuContent
        :class="
          cn(
            'z-[1200] min-w-[176px] overflow-hidden rounded-lg border border-studio-border bg-white p-1.5 shadow-[0_16px_40px_rgb(29_29_31_/_16%)]',
            contentClass
          )
        "
        :collision-padding="8"
      >
        <template v-for="item in items" :key="item.key">
          <ContextMenuSeparator v-if="item.separated" class="my-1 h-px bg-studio-border/70" />
          <ContextMenuItem
            :class="itemClass(item)"
            :disabled="Boolean(item.disabled)"
            @select="emit('select', item.key)"
          >
            <component :is="item.icon" v-if="item.icon" class="size-4" aria-hidden="true" />
            <span>{{ item.label }}</span>
          </ContextMenuItem>
        </template>
      </ContextMenuContent>
    </ContextMenuPortal>
  </ContextMenuRoot>
</template>
