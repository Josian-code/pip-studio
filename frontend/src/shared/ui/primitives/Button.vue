<script setup lang="ts">
import { computed } from "vue";
import AppButton from "@/shared/ui/button/AppButton.vue";

const props = withDefaults(
  defineProps<{
    variant?: "primary" | "secondary" | "ghost" | "link" | "danger" | "wechat" | undefined;
    size?: "sm" | "md" | "lg" | "icon" | undefined;
    loading?: boolean | undefined;
    disabled?: boolean | undefined;
    type?: "button" | "submit" | "reset" | undefined;
    ariaLabel?: string | undefined;
    class?: string | undefined;
  }>(),
  {
    variant: "secondary",
    size: "md",
    type: "button",
  }
);

const emit = defineEmits<{
  click: [event: MouseEvent];
}>();

const buttonType = computed(() => (props.variant === "primary" || props.variant === "wechat" ? "primary" : "default"));
const buttonSize = computed(() => {
  if (props.size === "sm") return "small";
  if (props.size === "lg") return "large";
  return props.size;
});

function handleClick(event: MouseEvent) {
  if (props.disabled || props.loading) return;
  emit("click", event);
}
</script>

<template>
  <AppButton
    :html-type="type"
    :class="props.class"
    :type="variant === 'ghost' ? 'text' : variant === 'link' ? 'link' : buttonType"
    :size="buttonSize"
    :danger="variant === 'danger'"
    :ghost="variant === 'secondary'"
    :loading="loading"
    :disabled="disabled"
    :aria-label="ariaLabel"
    @click="handleClick"
  >
    <slot />
  </AppButton>
</template>
