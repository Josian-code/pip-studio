<script setup lang="ts">
import { computed, useAttrs } from "vue";
import { X } from "lucide-vue-next";
import {
  Sheet,
  SheetClose,
  SheetContent,
  SheetDescription,
  SheetTitle,
} from "@/shared/ui/shadcn/sheet";
import { cn } from "@/shared/lib/cn";
import AppButton from "../button/AppButton.vue";

defineOptions({ name: "AppDrawer" });

const props = withDefaults(
  defineProps<{
    accessibleTitle?: string | undefined;
    closable?: boolean | undefined;
    description?: string | undefined;
    open?: boolean | undefined;
    placement?: "left" | "right" | "top" | "bottom" | undefined;
    title?: string | undefined;
    width?: number | string | undefined;
  }>(),
  {
    closable: true,
    open: false,
    placement: "right",
    width: 360,
  }
);

const emit = defineEmits<{
  "update:open": [value: boolean];
  close: [];
}>();

const attrs = useAttrs();
const drawerClass = computed(() => cn("p-0", attrs.class as string));
const drawerStyle = computed(() => {
  const size = typeof props.width === "number" ? `${props.width}px` : props.width;
  return props.placement === "left" || props.placement === "right" ? { width: size } : { minHeight: size };
});

function handleOpenChange(value: boolean) {
  emit("update:open", value);
  if (!value) emit("close");
}
</script>

<template>
  <Sheet :open="open" @update:open="handleOpenChange">
    <SheetContent :side="placement" :class="drawerClass" :style="drawerStyle" :show-close="false">
      <SheetTitle v-if="!title" class="sr-only">{{ accessibleTitle || "抽屉" }}</SheetTitle>
      <SheetDescription class="sr-only">
        {{ description || title || "抽屉内容" }}
      </SheetDescription>
      <header
        v-if="title || closable"
        class="flex items-center justify-between gap-4 border-b border-studio-line px-5 py-4"
      >
        <SheetTitle v-if="title">{{ title }}</SheetTitle>
        <SheetClose v-if="closable" as-child>
          <AppButton type="text" size="small" aria-label="关闭抽屉">
            <X class="size-4" aria-hidden="true" />
          </AppButton>
        </SheetClose>
      </header>
      <div class="min-h-0 flex-1 overflow-auto p-5">
        <slot />
      </div>
      <footer v-if="$slots['footer']" class="border-t border-studio-line p-5">
        <slot name="footer" />
      </footer>
    </SheetContent>
  </Sheet>
</template>
