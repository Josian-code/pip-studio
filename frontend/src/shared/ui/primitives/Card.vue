<script setup lang="ts">
import { computed } from "vue";
import { cn } from "@/shared/lib/cn";

const props = withDefaults(
  defineProps<{
    title?: string | undefined;
    description?: string | undefined;
    padded?: boolean | undefined;
    class?: string | undefined;
  }>(),
  {
    padded: true,
  }
);

const cardClass = computed(() =>
  cn(
    "studio-card-base text-studio-text",
    props.padded && "p-5",
    props.class
  )
);
</script>

<template>
  <section :class="cardClass">
    <header v-if="title || description || $slots['header']" class="mb-4">
      <slot name="header">
        <h3 v-if="title" class="text-base font-semibold leading-snug text-studio-text">{{ title }}</h3>
        <p v-if="description" class="mt-1 text-sm leading-6 text-studio-secondary">{{ description }}</p>
      </slot>
    </header>
    <slot />
  </section>
</template>
