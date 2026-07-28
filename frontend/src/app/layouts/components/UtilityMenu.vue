<script setup lang="ts">
import { Menu } from "lucide-vue-next";

import { AppButton } from "@/shared/ui";

interface UtilityMenuProps {
  buttonClass?: string | undefined;
  placement?: string | undefined;
  showLabel?: boolean | undefined;
}

withDefaults(defineProps<UtilityMenuProps>(), {
  buttonClass: "studio-more-tool",
  placement: "rightBottom",
  showLabel: false,
});

defineEmits<{
  action: [action: string];
}>();
</script>

<template>
  <AppButton :class="buttonClass" type="text" aria-label="更多">
    <Menu />
    <span v-if="showLabel">更多</span>
  </AppButton>
</template>
