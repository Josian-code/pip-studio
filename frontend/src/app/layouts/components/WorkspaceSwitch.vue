<script setup lang="ts">
import { ArrowLeftIcon, RectangleGroupIcon } from "@heroicons/vue/24/outline";
import { ArrowLeftIcon as ArrowLeftSolidIcon, RectangleGroupIcon as RectangleGroupSolidIcon } from "@heroicons/vue/24/solid";
import { AppMenuItem } from "@/shared/ui";

defineProps<{ managementConsoleActive?: boolean | undefined }>();
const emit = defineEmits<{ "switch-workspace-mode": [] }>();
</script>

<template>
  <AppMenuItem class="studio-nav-item" @click="emit('switch-workspace-mode')">
    <span class="studio-nav-icon" aria-hidden="true">
      <component :is="managementConsoleActive ? ArrowLeftIcon : RectangleGroupIcon" class="studio-rail-outline" />
      <component :is="managementConsoleActive ? ArrowLeftSolidIcon : RectangleGroupSolidIcon" class="studio-rail-solid" />
    </span>
    <span>{{ managementConsoleActive ? "返回前台" : "管理台" }}</span>
  </AppMenuItem>
</template>
