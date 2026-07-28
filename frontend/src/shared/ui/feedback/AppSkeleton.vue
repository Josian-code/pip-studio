<script setup lang="ts">
import Skeleton from "../primitives/Skeleton.vue";

defineOptions({ name: "AppSkeleton" });

const props = defineProps<{
  paragraph?: { rows?: number } | undefined;
}>();
</script>

<template>
  <Skeleton :rows="paragraph?.rows || 3" />
</template>
