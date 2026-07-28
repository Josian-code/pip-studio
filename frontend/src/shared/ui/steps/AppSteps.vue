<script setup lang="ts">
defineOptions({ name: "AppSteps" });

defineProps<{
  current?: number | undefined;
  direction?: "horizontal" | "vertical" | undefined;
  items?: Array<{ title?: string | undefined; description?: string | undefined }> | undefined;
}>();
</script>

<template>
  <ol v-bind="$attrs" class="grid gap-3">
    <li v-for="(item, index) in items || []" :key="index" class="flex gap-3">
      <span
        class="grid size-7 shrink-0 place-items-center rounded-full border text-xs font-semibold"
        :class="
          index <= (current || 0)
            ? 'border-studio-primary bg-studio-primary text-white'
            : 'border-studio-line text-studio-faint'
        "
      >
        {{ index + 1 }}
      </span>
      <span class="grid gap-1">
        <strong class="text-sm text-studio-text">{{ item.title }}</strong>
        <small v-if="item.description" class="text-xs text-studio-faint">{{ item.description }}</small>
      </span>
    </li>
  </ol>
</template>
