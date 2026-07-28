<script setup lang="ts">
import { computed } from "vue";
import { useRoute } from "vue-router";

import { AiReducerRouteView } from "@/features/content/aigc";
import { DraftsRouteView } from "@/features/content/library";

const route = useRoute();
const isAiReducer = computed(() => route.query["tool"] === "ai-reducer");
</script>

<template>
  <AiReducerRouteView v-if="isAiReducer" />
  <DraftsRouteView v-else />
</template>
