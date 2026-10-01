<script setup lang="ts">
import { computed } from "vue";
import { useRoute } from "vue-router";
import { AppAlert } from "@/shared/ui";

const route = useRoute();
const reason = computed(() => {
  switch (route.query["reason"]) {
    case "invalidIdentity": return "原链接包含无效的作品或任务定位，请从原作品重新打开。";
    case "ambiguousIdentity": return "原链接同时包含不同的作品或来源定位，无法判断应恢复哪一项。";
    default: return "原链接包含无法核对的创作条件，请从原作品或创作入口重新选择。";
  }
});
</script>

<template>
  <main class="creative-workspace">
    <header class="creative-header"><h1>原创作链接待核对</h1></header>
    <AppAlert type="warning" :message="reason" />
    <div class="creative-row">
      <RouterLink to="/drafts">返回作品</RouterLink>
      <RouterLink to="/creation">开始新创作</RouterLink>
    </div>
  </main>
</template>

<style src="../styles/CreativeWorkspace.css"></style>
