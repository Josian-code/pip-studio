<script setup lang="ts">
import { computed } from "vue";
import { X } from "lucide-vue-next";
import { Dialog, DialogClose, DialogContent, DialogDescription, DialogTitle } from "@/shared/ui/shadcn/dialog";
import { cn } from "@/shared/lib/cn";
import Button from "./Button.vue";

const props = defineProps<{
  open: boolean;
  title?: string | undefined;
  description?: string | undefined;
  class?: string | undefined;
}>();

const emit = defineEmits<{
  "update:open": [value: boolean];
  close: [];
}>();

const dialogClass = computed(() => cn("w-[min(560px,calc(100vw-32px))] max-w-none gap-0 p-0", props.class));

function close() {
  emit("update:open", false);
  emit("close");
}
</script>

<template>
  <Dialog :open="open" @update:open="emit('update:open', $event)">
    <DialogContent :class="dialogClass" :show-close="false">
      <header
        class="grid min-h-[64px] grid-cols-[minmax(0,1fr)_auto] items-start gap-4 px-6 py-5"
      >
        <div class="min-w-0">
          <DialogTitle v-if="title">{{ title }}</DialogTitle>
          <DialogDescription v-if="description" class="mt-1">{{ description }}</DialogDescription>
        </div>
        <DialogClose as-child>
          <Button variant="ghost" size="icon" aria-label="关闭弹窗" @click="close">
            <X class="size-4" aria-hidden="true" />
          </Button>
        </DialogClose>
      </header>
      <div class="px-6 py-5">
        <slot />
      </div>
      <footer
        v-if="$slots['footer']"
        class="flex justify-end gap-2 px-6 py-4"
      >
        <slot name="footer" />
      </footer>
    </DialogContent>
  </Dialog>
</template>
