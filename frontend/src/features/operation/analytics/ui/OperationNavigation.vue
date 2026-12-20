<script setup lang="ts">
import { ChartNoAxesCombined, LayoutDashboard } from "lucide-vue-next";
</script>

<template>
  <nav aria-label="运营功能" class="mb-5 flex items-center gap-1 border-b border-studio-line text-sm">
    <RouterLink
      v-for="item in [
        { path: '/operation/overview', label: '运营总览', icon: LayoutDashboard },
        { path: '/operation/analytics', label: '数据复盘', icon: ChartNoAxesCombined },
      ]"
      :key="item.path"
      :to="item.path"
      class="-mb-px flex items-center gap-1.5 whitespace-nowrap border-b-2 border-transparent px-2 sm:gap-2 sm:px-4 py-3 text-studio-secondary hover:text-studio-text"
      exact-active-class="!border-studio-primary font-semibold !text-studio-text"
    >
      <component :is="item.icon" class="hidden size-4 sm:block" aria-hidden="true" />{{ item.label }}
    </RouterLink>
  </nav>
</template>
