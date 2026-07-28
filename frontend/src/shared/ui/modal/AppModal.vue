<script setup lang="ts">
import { computed, useAttrs } from "vue";
import { X } from "lucide-vue-next";
import { Dialog, DialogClose, DialogContent, DialogDescription, DialogTitle } from "@/shared/ui/shadcn/dialog";
import { cn } from "@/shared/lib/cn";
import AppButton from "../button/AppButton.vue";

defineOptions({ name: "AppModal" });

const props = withDefaults(
  defineProps<{
    bodyClass?: string | undefined;
    cancelText?: string | undefined;
    centered?: boolean | undefined;
    closable?: boolean | undefined;
    confirmLoading?: boolean | undefined;
    description?: string | undefined;
    footer?: unknown | undefined;
    maskClosable?: boolean | undefined;
    okText?: string | undefined;
    open?: boolean | undefined;
    overlayClass?: string | undefined;
    size?: "sm" | "md" | "lg" | "xl" | "fullscreen" | undefined;
    title?: string | undefined;
    width?: number | string | undefined;
  }>(),
  {
    cancelText: "取消",
    closable: true,
    maskClosable: true,
    okText: "确认",
    open: false,
    size: "md",
  }
);

type ModalSize = "sm" | "md" | "lg" | "xl" | "fullscreen";

const emit = defineEmits<{
  "update:open": [value: boolean];
  cancel: [];
  ok: [];
}>();

const attrs = useAttrs();

const sizeWidthMap = {
  sm: "420px",
  md: "560px",
  lg: "720px",
  xl: "960px",
  fullscreen: "min(1120px, calc(100vw - 32px))",
} satisfies Record<ModalSize, string>;

const dialogStyle = computed(() => {
  const resolvedWidth = props.width === undefined ? sizeWidthMap[props.size] : props.width;
  return {
    width: typeof resolvedWidth === "number" ? `${resolvedWidth}px` : resolvedWidth,
    maxWidth: "calc(100vw - 32px)",
  };
});
const dialogClass = computed(() => cn("max-w-none gap-0 p-0", attrs.class as string));
const bodyClass = computed(() =>
  cn(
    "min-h-0 overflow-y-auto px-6 py-5 text-sm leading-5 text-studio-text",
    !props.title && !props.description && "pt-6",
    props.bodyClass
  )
);

function close() {
  emit("update:open", false);
  emit("cancel");
}

function handleOpenChange(value: boolean) {
  emit("update:open", value);
  if (!value) emit("cancel");
}

function handleInteractOutside(event: Event) {
  if (!props.maskClosable) {
    event.preventDefault();
  }
}
</script>

<template>
  <Dialog :open="open" @update:open="handleOpenChange">
    <DialogContent
      :class="dialogClass"
      :overlay-class="overlayClass"
      :style="dialogStyle"
      :show-close="false"
      @interact-outside="handleInteractOutside"
    >
      <DialogTitle v-if="$slots['header-content']" class="sr-only">
        {{ title || "弹窗" }}
      </DialogTitle>
      <DialogTitle v-else-if="!title" class="sr-only">弹窗</DialogTitle>
      <header
        v-if="title || description || closable || $slots['header-actions'] || $slots['header-content']"
        class="grid min-h-[64px] grid-cols-[minmax(0,1fr)_auto] items-start gap-4 px-6 py-5"
      >
        <div class="min-w-0">
          <slot v-if="$slots['header-content']" name="header-content" />
          <template v-else>
            <DialogTitle v-if="title" class="m-0">
              {{ title }}
            </DialogTitle>
            <DialogDescription v-if="description" class="mt-1 max-w-[62ch]">
              {{ description }}
            </DialogDescription>
          </template>
        </div>
        <div class="flex shrink-0 items-start gap-2">
          <slot name="header-actions" />
          <DialogClose v-if="closable" as-child>
            <AppButton type="text" size="small" aria-label="关闭弹窗">
              <X class="size-4" aria-hidden="true" />
            </AppButton>
          </DialogClose>
        </div>
      </header>
      <div :class="bodyClass">
        <slot />
      </div>
      <footer
        v-if="$slots['footer'] || footer !== null"
        class="flex min-h-[68px] items-center justify-end gap-2 px-6 py-4"
      >
        <slot name="footer">
          <AppButton @click="close">{{ cancelText }}</AppButton>
          <AppButton type="primary" :loading="confirmLoading" @click="emit('ok')">{{ okText }}</AppButton>
        </slot>
      </footer>
    </DialogContent>
  </Dialog>
</template>
