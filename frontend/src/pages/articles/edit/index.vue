<script setup lang="ts">
import { WriterWorkbenchRouteView } from "@/features/content/creation";
</script>

<template>
  <WriterWorkbenchRouteView :show-composer-fallback="false" fallback-message="文章加载失败，请返回草稿列表后重试。" />
</template>
