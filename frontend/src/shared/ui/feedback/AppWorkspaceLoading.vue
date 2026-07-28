<script setup lang="ts">
defineOptions({ name: "AppWorkspaceLoading" });

withDefaults(
  defineProps<{
    compact?: boolean | undefined;
  }>(),
  {
    compact: false,
  }
);
</script>

<template>
  <div
    class="app-workspace-loading"
    :class="{ 'is-compact': compact }"
    role="status"
    aria-busy="true"
    aria-label="工作区加载中"
  >
    <span class="app-workspace-loading-label">工作区加载中</span>
  </div>
</template>

<style scoped>
.app-workspace-loading {
  width: 100%;
  min-height: min(52vh, 520px);
}

.app-workspace-loading.is-compact {
  min-height: 240px;
}

.app-workspace-loading-label {
  position: absolute;
  width: 1px;
  height: 1px;
  padding: 0;
  margin: -1px;
  overflow: hidden;
  white-space: nowrap;
  border: 0;
  clip: rect(0, 0, 0, 0);
}
</style>
