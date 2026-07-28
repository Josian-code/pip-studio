<script setup lang="ts">
import { computed } from "vue";
import { useRoute } from "vue-router";

import { PublishConfirmationRouteView, PublishRecordsRouteView } from "@/features/publish";

const route = useRoute();
const hasContentItemId = computed(() => Boolean(route.query["contentItemId"]));
</script>

<template>
  <PublishConfirmationRouteView v-if="hasContentItemId" />
  <PublishRecordsRouteView v-else />
</template>
