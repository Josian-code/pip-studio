<script setup lang="ts">
import { computed } from "vue";
import { useRoute } from "vue-router";
import { History } from "lucide-vue-next";
import { legacyRecoveryLocation } from "../model/legacy-creation-recovery";

const props = defineProps<{ origin: "article" | "image" }>();
const route = useRoute();
const location = computed(() => legacyRecoveryLocation(route.query, props.origin));
</script>

<template>
  <RouterLink v-if="location" class="creative-row" :to="location">
    <History class="size-4" aria-hidden="true" />核对原任务状态
  </RouterLink>
</template>

<style scoped>
a {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  margin: 0 0 12px;
  font-size: 13px;
  color: var(--studio-ui-text);
}
</style>
