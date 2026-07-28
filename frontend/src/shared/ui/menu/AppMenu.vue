<script setup lang="ts">
import { computed } from "vue";
import type { HTMLAttributes } from "vue";
import { cn } from "@/shared/lib/cn";

defineOptions({ name: "AppMenu", inheritAttrs: false });

const props = withDefaults(
  defineProps<{
    class?: HTMLAttributes["class"];
    orientation?: "vertical" | "horizontal" | undefined;
  }>(),
  {
    orientation: "vertical",
  }
);

const menuClass = computed(() =>
  cn(
    "app-menu",
    props.orientation === "vertical" ? "flex flex-col" : "flex flex-row items-center",
    props.class
  )
);
</script>

<template>
  <nav v-bind="$attrs" :class="menuClass">
    <slot />
  </nav>
</template>
