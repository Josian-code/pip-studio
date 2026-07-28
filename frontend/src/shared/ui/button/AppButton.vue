<script setup lang="ts">
import { computed, defineComponent, h, isVNode, useAttrs, type Component } from "vue";
import { Loader2 } from "lucide-vue-next";
import { Button as ShadcnButton } from "@/shared/ui/shadcn/button";
import { cn } from "@/shared/lib/cn";

defineOptions({ name: "AppButton" });

const props = withDefaults(
  defineProps<{
    block?: boolean | undefined;
    danger?: boolean | undefined;
    disabled?: boolean | undefined;
    ghost?: boolean | undefined;
    htmlType?: "button" | "submit" | "reset" | undefined;
    icon?: Component | unknown | undefined;
    loading?: boolean | undefined;
    size?: "small" | "middle" | "large" | "sm" | "md" | "lg" | "icon" | undefined;
    type?: "primary" | "default" | "dashed" | "link" | "text" | "button" | "submit" | "reset" | undefined;
  }>(),
  {
    htmlType: "button",
    size: "middle",
    type: "default",
  }
);

const emit = defineEmits<{
  click: [event: MouseEvent];
}>();

const attrs = useAttrs();

const RenderIcon = defineComponent({
  props: {
    icon: {
      type: null,
      required: true,
    },
  },
  setup(iconProps) {
    return () => {
      if (isVNode(iconProps.icon)) return iconProps.icon;
      return iconProps.icon ? h(iconProps.icon as Component, { class: "size-4", "aria-hidden": "true" }) : null;
    };
  },
});

const nativeType = computed(() => {
  if (props.type === "submit" || props.type === "reset" || props.type === "button") return props.type;
  return props.htmlType;
});

const variant = computed(() => {
  if (props.type === "link") return "link";
  if (props.type === "text") return "ghost";
  if (props.danger) return "destructive";
  if (props.ghost || props.type === "dashed") return "outline";
  if (props.type === "primary") return "default";
  return "outline";
});

const buttonSize = computed(() => {
  if (props.size === "small" || props.size === "sm") return "sm";
  if (props.size === "large" || props.size === "lg") return "lg";
  if (props.size === "icon") return "icon";
  return "default";
});

const buttonClass = computed(() =>
  cn(
    "app-button",
    props.block && "w-full",
    props.type === "primary" && !props.danger && !props.ghost && "app-button-primary-gradient",
    props.type === "primary" && !props.danger && props.ghost && "border-studio-lineStrong text-studio-text",
    props.type === "text" && "border-transparent bg-transparent shadow-none hover:bg-studio-muted",
    props.type === "link" && "h-auto border-transparent bg-transparent px-0 shadow-none",
    attrs.class as string
  )
);

function handleClick(event: MouseEvent) {
  if (props.disabled || props.loading) return;
  emit("click", event);
}
</script>

<template>
  <ShadcnButton
    v-bind="{ ...$attrs, class: undefined }"
    :type="nativeType"
    :variant="variant"
    :size="buttonSize"
    :class="buttonClass"
    :disabled="disabled || loading"
    @click="handleClick"
  >
    <Loader2 v-if="loading" class="size-4 animate-spin" aria-hidden="true" />
    <RenderIcon v-else-if="icon" :icon="icon" />
    <slot v-else name="icon"></slot>
    <slot></slot>
  </ShadcnButton>
</template>
