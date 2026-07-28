<script setup lang="ts">
import { computed } from "vue";
import type { HTMLAttributes } from "vue";
import { Button as ShadcnButton } from "@/shared/ui/shadcn/button";
import { cn } from "@/shared/lib/cn";

defineOptions({ name: "AppMenuItem", inheritAttrs: false });

const props = withDefaults(
  defineProps<{
    active?: boolean | undefined;
    class?: HTMLAttributes["class"];
    disabled?: boolean | undefined;
  }>(),
  {
    active: false,
    disabled: false,
  }
);

const emit = defineEmits<{
  click: [event: MouseEvent];
}>();

const itemClass = computed(() =>
  cn(
    "app-menu-item h-auto min-h-10 justify-start border-transparent bg-transparent px-3 py-2 text-[14px] leading-5 shadow-none",
    props.active && "active",
    props.class
  )
);

function handleClick(event: MouseEvent) {
  if (props.disabled) return;
  emit("click", event);
}
</script>

<template>
  <ShadcnButton
    v-bind="$attrs"
    type="button"
    variant="ghost"
    :class="itemClass"
    :disabled="disabled"
    :data-active="active ? 'true' : undefined"
    @click="handleClick"
  >
    <slot />
  </ShadcnButton>
</template>
