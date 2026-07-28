<script setup lang="ts">
interface PageHeroProps {
  description?: string | undefined;
  eyebrow?: string | undefined;
  title?: string | undefined;
}

withDefaults(defineProps<PageHeroProps>(), {
  description: "",
  eyebrow: "",
  title: "",
});
</script>

<template>
  <section class="page-hero-ai">
    <div>
      <span v-if="eyebrow" class="page-hero-ai__eyebrow">{{ eyebrow }}</span>
      <h1 v-if="title">{{ title }}</h1>
      <p v-if="description">{{ description }}</p>
    </div>
    <slot name="actions"></slot>
  </section>
</template>
