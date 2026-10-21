<script setup lang="ts">
import { Avatar } from 'ant-design-vue';
import { UserRound } from 'lucide-vue-next';
import { resolveSocialPlatformLogoUrl } from '../lib/social-platform-logo';
const assetBase = import.meta.env.BASE_URL;
withDefaults(defineProps<{ src?: null | string; size?: number }>(), {
  size: 40,
  src: null,
});
</script>
<template>
  <Avatar
    class="account-avatar"
    :size="size"
    :src="resolveSocialPlatformLogoUrl(src, assetBase)"
  >
    <template #icon><UserRound :size="size / 2" aria-hidden="true" /></template>
  </Avatar>
</template>
<style scoped>
.account-avatar {
  display: inline-flex;
  flex-shrink: 0;
  align-items: center;
  justify-content: center;
  vertical-align: middle;
}
</style>
