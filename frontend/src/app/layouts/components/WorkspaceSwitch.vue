<script setup lang="ts">
import { ArrowLeft, PanelLeft } from "lucide-vue-next";
import { AppMenuItem } from "@/shared/ui";

defineProps<{ managementConsoleActive?: boolean | undefined }>();
const emit = defineEmits<{ "switch-workspace-mode": [] }>();
</script>

<template>
  <AppMenuItem class="studio-nav-item" @click="emit('switch-workspace-mode')">
    <ArrowLeft v-if="managementConsoleActive" class="studio-nav-icon" aria-hidden="true" />
    <PanelLeft v-else :stroke-width="1.5" class="studio-nav-icon" aria-hidden="true" />
    <span>{{ managementConsoleActive ? "返回前台" : "管理台" }}</span>
  </AppMenuItem>
</template>
