<script setup lang="ts">
import { computed, ref, useAttrs } from "vue";
import { Popover, PopoverContent, PopoverTrigger } from "@/shared/ui/shadcn/popover";
import { cn } from "@/shared/lib/cn";

defineOptions({ name: "AppPopover" });

const props = withDefaults(
  defineProps<{
    overlayClassName?: string | undefined;
    placement?: string | undefined;
    trigger?: string | undefined;
  }>(),
  {
    placement: "bottom",
    trigger: "hover",
  }
);

const attrs = useAttrs();
const open = ref(false);

const side = computed(() => {
  const placement = props.placement.toLowerCase();
  if (placement.startsWith("right")) return "right";
  if (placement.startsWith("left")) return "left";
  if (placement.startsWith("top")) return "top";
  return "bottom";
});

const align = computed(() => {
  const placement = props.placement.toLowerCase();
  if (placement.endsWith("left") || placement.endsWith("top")) return "start";
  if (placement.endsWith("right") || placement.endsWith("bottom")) return "end";
  return "center";
});

const contentClass = computed(() =>
  cn(
    "w-auto min-w-[220px] p-3",
    props.trigger === "hover" && "pointer-events-auto",
    props.overlayClassName,
    attrs.class as string
  )
);

function close() {
  open.value = false;
}

function handleTriggerMouseenter() {
  if (props.trigger === "hover") {
    open.value = true;
  }
}

function handleTriggerClick(event: MouseEvent) {
  if (props.trigger !== "click") return;
  event.stopPropagation();
  open.value = true;
}
</script>

<template>
  <Popover v-model:open="open">
    <PopoverTrigger as-child>
      <span class="inline-flex" @click="handleTriggerClick" @mouseenter="handleTriggerMouseenter">
        <slot :open="open" :close="close" />
      </span>
    </PopoverTrigger>
    <PopoverContent
      v-bind="{ ...attrs, class: undefined }"
      :side="side"
      :align="align"
      :side-offset="8"
      :class="contentClass"
      @mouseleave="trigger === 'hover' && close()"
    >
      <slot name="content" :open="open" :close="close" />
    </PopoverContent>
  </Popover>
</template>
