<script setup lang="ts">
import { Menu } from "lucide-vue-next";

import { AppButton, AppLayoutHeader } from "@/shared/ui";

interface AppHeaderProps {
  session?: unknown;
}

withDefaults(defineProps<AppHeaderProps>(), {
  session: () => ({ authenticated: false }),
});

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
    </div>
  </AppLayoutHeader>
</template>
