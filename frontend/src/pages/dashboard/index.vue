<script setup lang="ts">
import { computed, inject, type Ref } from "vue";
import { DashboardRouteView } from "@/features/operation";
type Session = {
  activeWorkspaceId?: string | number;
  user?: { id?: string | number };
  permissions: string[];
  authenticated: boolean;
};
const session = inject<Ref<Session>>("shellSession");
const owner = computed(() => {
  const current = session?.value;
  if (!current?.authenticated || !current.user?.id || !current.activeWorkspaceId) return "";
  return JSON.stringify([current.user.id, current.activeWorkspaceId, [...current.permissions].sort()]);
});
</script>

<template>
  <DashboardRouteView :key="owner" :owner="owner" />
</template>
