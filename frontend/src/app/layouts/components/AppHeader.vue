<script setup lang="ts">
import { computed } from "vue";
import { ArrowLeft, LayoutDashboard, Menu } from "lucide-vue-next";

import { AppButton, AppLayoutHeader } from "@/shared/ui";

interface AppHeaderProps {
  managementConsoleActive?: boolean | undefined;
  session?: unknown;
  showWorkspaceSwitch?: boolean | undefined;
}

const props = withDefaults(defineProps<AppHeaderProps>(), {
  managementConsoleActive: false,
  session: () => ({ authenticated: false }),
  showWorkspaceSwitch: false,
});

const emit = defineEmits<{
  "open-mobile-nav": [];
  "switch-workspace-mode": [];
}>();

const workspaceSwitchIcon = computed(() => props.managementConsoleActive ? ArrowLeft : LayoutDashboard);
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
    <div class="studio-header-right">
      <AppButton
        v-if="showWorkspaceSwitch"
        class="studio-workspace-switch"
        :icon="workspaceSwitchIcon"
        @click="emit('switch-workspace-mode')"
      >
        {{ managementConsoleActive ? "返回前台" : "管理台" }}
      </AppButton>
    </div>
  </AppLayoutHeader>
</template>
