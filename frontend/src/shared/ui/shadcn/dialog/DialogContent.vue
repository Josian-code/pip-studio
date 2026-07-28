<script setup lang="ts">
import type { DialogContentEmits, DialogContentProps } from "reka-ui";
import type { HTMLAttributes } from "vue";
import { useAttrs } from "vue";
import { reactiveOmit } from "@vueuse/core";
import { X } from "lucide-vue-next";
import { DialogClose, DialogContent, DialogOverlay, DialogPortal, useForwardPropsEmits } from "reka-ui";
import { cn } from "@/shared/lib/cn";
import { withoutUndefinedProps } from "@/shared/lib/props";

defineOptions({
  inheritAttrs: false,
});

const props = withDefaults(
  defineProps<
    DialogContentProps & {
      class?: HTMLAttributes["class"];
      overlayClass?: HTMLAttributes["class"];
      showClose?: boolean;
    }
  >(),
  {
    showClose: true,
  }
);
const emits = defineEmits<DialogContentEmits>();

const attrs = useAttrs();
const delegatedProps = reactiveOmit(props, "class", "overlayClass", "showClose");

const forwarded = useForwardPropsEmits(delegatedProps, emits);
</script>

<template>
  <DialogPortal>
    <DialogOverlay
      :class="
        cn(
          'fixed inset-0 z-50 bg-black/25 backdrop-blur-[2px] data-[state=open]:animate-in data-[state=closed]:animate-out data-[state=closed]:fade-out-0 data-[state=open]:fade-in-0',
          props.overlayClass
        )
      "
    />
    <DialogContent
      v-bind="{ ...withoutUndefinedProps(forwarded as Record<string, unknown>), ...attrs }"
      :class="
        cn(
          'app-dialog-content fixed left-1/2 top-1/2 z-50 grid w-full max-w-lg max-h-[calc(100dvh-32px)] gap-4 overflow-hidden rounded-studioXl border border-studio-line bg-white p-6 text-studio-text shadow-studio',
          props.class
        )
      "
    >
      <slot />

      <DialogClose
        v-if="showClose"
        class="absolute right-4 top-4 rounded-studioSm p-1 opacity-70 ring-offset-background transition-opacity hover:bg-accent hover:opacity-100 focus:outline-none focus:ring-2 focus:ring-ring/20 focus:ring-offset-2 disabled:pointer-events-none"
      >
        <X class="w-4 h-4" />
        <span class="sr-only">关闭</span>
      </DialogClose>
    </DialogContent>
  </DialogPortal>
</template>

<style>
.app-dialog-content {
  transform: translate3d(-50%, -50%, 0) scale(1);
  transform-origin: center center;
}

.app-dialog-content[data-state="open"] {
  animation: app-dialog-content-in 180ms cubic-bezier(0.16, 1, 0.3, 1);
}

.app-dialog-content[data-state="closed"] {
  animation: app-dialog-content-out 140ms cubic-bezier(0.4, 0, 0.2, 1);
}

@keyframes app-dialog-content-in {
  from {
    opacity: 0;
    transform: translate3d(-50%, -50%, 0) scale(0.96);
  }

  to {
    opacity: 1;
    transform: translate3d(-50%, -50%, 0) scale(1);
  }
}

@keyframes app-dialog-content-out {
  from {
    opacity: 1;
    transform: translate3d(-50%, -50%, 0) scale(1);
  }

  to {
    opacity: 0;
    transform: translate3d(-50%, -50%, 0) scale(0.98);
  }
}

@media (prefers-reduced-motion: reduce) {
  .app-dialog-content[data-state="open"],
  .app-dialog-content[data-state="closed"] {
    animation: none;
  }
}
</style>
