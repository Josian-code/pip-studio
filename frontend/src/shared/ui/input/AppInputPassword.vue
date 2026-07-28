<script setup lang="ts">
import { computed, ref, useAttrs } from "vue";
import { Eye, EyeOff } from "lucide-vue-next";

import AppButton from "../button/AppButton.vue";
import AppInput from "./AppInput.vue";

defineOptions({ name: "AppInputPassword", inheritAttrs: false });

const attrs = useAttrs();
const visible = ref(false);
const inputType = computed(() => (visible.value ? "text" : "password"));
const toggleLabel = computed(() => (visible.value ? "隐藏密码" : "显示密码"));
const disabled = computed(() => Boolean(attrs["disabled"]));
</script>

<template>
  <span class="relative inline-flex w-full items-center">
    <AppInput v-bind="$attrs" class="pr-12" :type="inputType" />
    <AppButton
      class="absolute right-2 top-1/2 inline-flex h-7 w-7 -translate-y-1/2 items-center justify-center rounded-full text-studio-faint transition hover:bg-studio-muted hover:text-studio-text focus:outline-none focus:ring-2 focus:ring-studio-blue/20 disabled:cursor-not-allowed disabled:opacity-45"
      type="text"
      size="icon"
      :aria-label="toggleLabel"
      :aria-pressed="visible"
      :disabled="disabled"
      @click="visible = !visible"
    >
      <EyeOff v-if="visible" :size="16" />
      <Eye v-else :size="16" />
    </AppButton>
  </span>
</template>
