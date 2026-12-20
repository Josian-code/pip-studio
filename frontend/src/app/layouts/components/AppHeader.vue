<script setup lang="ts">
import { TaskShortcut } from "@/features/execution/task";
import { Menu } from "lucide-vue-next";

import { AppButton, AppLayoutHeader } from "@/shared/ui";

const emit = defineEmits<{
  "open-mobile-nav": [];
}>();
</script>

<template>
  <AppLayoutHeader class="studio-header">
    <div class="studio-header-left">
      <AppButton
        class="studio-mobile-menu"
        type="text"
        size="icon"
        aria-label="打开导航"
        @click="emit('open-mobile-nav')"
      >
        <Menu />
      </AppButton>
      <TaskShortcut mobile />
    </div>
  </AppLayoutHeader>
</template>
