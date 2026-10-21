<script setup lang="ts">
import { Page } from '@vben/common-ui';
import { computed } from 'vue';
import { useRoute } from 'vue-router';

import PlatformAccountManagementPanel from './PlatformAccountManagementPanel.vue';

const route = useRoute();
const platformKey = computed(() =>
  typeof route.query.platformKey === 'string' ? route.query.platformKey.trim() : '');
const workspaceId = computed(() =>
  typeof route.query.workspaceId === 'string' ? route.query.workspaceId.trim() : '');
</script>

<template>
  <Page auto-content-height title="社交账号管理" description="查看各平台账号，维护账号资料。" content-class="min-w-0">
    <PlatformAccountManagementPanel
      :key="`${workspaceId}:${platformKey}`"
      :initial-platform-key="platformKey"
      :initial-workspace-id="workspaceId"
    />
  </Page>
</template>
