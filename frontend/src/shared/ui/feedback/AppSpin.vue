<script setup lang="ts">
import { Loader2 } from "lucide-vue-next";

defineOptions({ name: "AppSpin" });
</script>

<template>
  <span class="inline-flex items-center justify-center text-studio-secondary" aria-busy="true">
    <Loader2 class="size-5 animate-spin" aria-hidden="true" />
    <slot />
  </span>
</template>
