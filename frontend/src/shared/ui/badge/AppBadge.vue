<script setup lang="ts">
defineOptions({ name: "AppBadge" });

defineProps<{
  count?: number | undefined;
  numberStyle?: Record<string, string> | undefined;
  offset?: [number, number] | undefined;
}>();
</script>

<template>
  <span class="relative inline-flex">
    <slot />
    <span
      v-if="count"
      class="absolute -right-1 -top-1 grid min-h-4 min-w-4 place-items-center rounded-full bg-studio-primary px-1 text-[10px] font-semibold leading-none text-white"
      :style="numberStyle"
    >
      {{ count > 99 ? "99+" : count }}
    </span>
  </span>
</template>
