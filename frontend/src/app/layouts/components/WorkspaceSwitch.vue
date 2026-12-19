<script setup lang="ts">
import { ArrowLeft, LayoutDashboard } from "lucide-vue-next";
import { AppMenuItem } from "@/shared/ui";

defineProps<{ managementConsoleActive?: boolean | undefined }>();
const emit = defineEmits<{ "switch-workspace-mode": [] }>();
</script>

<template>
  <AppMenuItem class="studio-nav-item" @click="emit('switch-workspace-mode')">
    <component :is="managementConsoleActive ? ArrowLeft : LayoutDashboard" class="studio-nav-icon" aria-hidden="true" />
    <span>{{ managementConsoleActive ? "返回前台" : "管理台" }}</span>
  </AppMenuItem>
</template>
