<script setup lang="ts">
import { computed, ref, watch } from "vue";
import { PlatformAvatar } from "@/entities/platform";
import { accountAvatar, xAvatarHandle } from "../../lib/social-avatar";

const props = defineProps<{
  source?: string | undefined;
  original?: string | undefined;
  platform?: string | undefined;
  channelIcon?: boolean;
}>();
const handle = computed(() => xAvatarHandle(props.source));
// Template channels can inherit an icon that is not the user's profile picture.
const known = computed(() =>
  !(props.channelIcon && handle.value) && props.original !== props.platform ? props.original : ""
);
const avatar = ref("");
watch(() => known.value ? "" : handle.value, async (handle, _, cleanup) => {
  let current = true;
  cleanup(() => { current = false; });
  avatar.value = "";
  if (handle) {
    const url = await accountAvatar(handle);
    if (current) avatar.value = url;
  }
}, { immediate: true });
</script>
<template>
  <PlatformAvatar :src="known || avatar || platform" :fallback-src="platform" />
</template>
