<script setup lang="ts">
import { computed, ref } from "vue";
import { Tooltip, TooltipContent, TooltipProvider, TooltipTrigger } from "@/shared/ui/shadcn/tooltip";

defineOptions({ name: "AppTooltip" });

const props = withDefaults(
  defineProps<{
    placement?: string | undefined;
    title?: string | undefined;
    asChild?: boolean;
  }>(),
  {
    placement: "top",
    title: "",
  }
);

const open = ref(false);

const side = computed(() => {
  if (props.placement?.startsWith("bottom")) return "bottom";
  if (props.placement?.startsWith("left")) return "left";
  if (props.placement?.startsWith("right")) return "right";
  return "top";
});

const align = computed(() => {
  if (props.placement?.endsWith("start")) return "start";
  if (props.placement?.endsWith("end")) return "end";
  return "center";
});
</script>

<template>
  <TooltipProvider :delay-duration="180">
    <Tooltip v-model:open="open">
      <TooltipTrigger v-if="asChild" as-child><slot /></TooltipTrigger>
      <TooltipTrigger v-else as-child>
        <span class="app-tooltip inline-flex">
          <slot />
        </span>
      </TooltipTrigger>
      <TooltipContent v-if="title || $slots['title']" :side="side" :align="align" :side-offset="8">
        <slot name="title">{{ title }}</slot>
      </TooltipContent>
    </Tooltip>
  </TooltipProvider>
</template>
