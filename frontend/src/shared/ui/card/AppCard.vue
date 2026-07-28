<script setup lang="ts">
import { computed, useAttrs } from "vue";
import { cn } from "@/shared/lib/cn";

defineOptions({ name: "AppCard" });

const props = withDefaults(
  defineProps<{
    active?: boolean | undefined;
    bordered?: boolean | undefined;
    disabled?: boolean | undefined;
    dropTarget?: boolean | undefined;
    dragging?: boolean | undefined;
    interactive?: boolean | undefined;
    loading?: boolean | undefined;
    padded?: boolean | undefined;
    title?: string | undefined;
  }>(),
  {
    padded: true,
  }
);

const attrs = useAttrs();
const cardClass = computed(() =>
  cn(
    "studio-card-base",
    props.padded === true && "p-5",
    props.bordered === true && "studio-card-base--bordered",
    props.interactive === true && "studio-card-base--interactive",
    props.active === true && "studio-card-base--active",
    props.dropTarget === true && "studio-card-base--drop-target",
    props.dragging === true && "studio-card-base--dragging",
    props.disabled === true && "studio-card-base--disabled",
    attrs.class as string
  )
);
</script>

<template>
  <section v-bind="{ ...$attrs, class: undefined }" :class="cardClass" :aria-busy="loading">
    <header v-if="title || $slots['title'] || $slots['extra']" class="mb-4 flex items-start justify-between gap-4">
      <h3 v-if="title || $slots['title']" class="text-base font-semibold text-studio-text">
        <slot name="title">{{ title }}</slot>
      </h3>
      <div v-if="$slots['extra']">
        <slot name="extra" />
      </div>
    </header>
    <div v-if="loading" class="grid gap-3">
      <span class="h-4 animate-pulse rounded-studioXs bg-studio-muted"></span>
      <span class="h-4 w-4/5 animate-pulse rounded-studioXs bg-studio-muted"></span>
      <span class="h-4 w-3/5 animate-pulse rounded-studioXs bg-studio-muted"></span>
    </div>
    <slot v-else />
  </section>
</template>
