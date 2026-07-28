<script setup lang="ts">
import { LayoutGrid, Link2, Palette } from "lucide-vue-next";
import type { TemplateCategoryDisplay } from "../types";

interface TemplateScopeSidebarProps {
  activeScope?: string | undefined;
  selectedSystemCategory?: string | undefined;
  systemCategories?: TemplateCategoryDisplay[] | undefined;
}

withDefaults(defineProps<TemplateScopeSidebarProps>(), {
  activeScope: "all",
  selectedSystemCategory: "",
  systemCategories: () => [],
});

const emit = defineEmits<{
  "update:activeScope": [scope: string];
  "update:selectedSystemCategory": [category: string];
}>();
</script>

<template>
  <aside class="browser-sidebar">
    <div class="sidebar-block">
      <span class="sidebar-title">范围</span>
      <button
        class="sidebar-pill"
        :class="{ active: activeScope === 'all' }"
        @click="emit('update:activeScope', 'all')"
      >
        <LayoutGrid />
        <span>全部</span>
      </button>
      <button
        class="sidebar-pill"
        :class="{ active: activeScope === 'system' }"
        @click="emit('update:activeScope', 'system')"
      >
        <Palette />
        <span>系统</span>
      </button>
      <button
        class="sidebar-pill"
        :class="{ active: activeScope === 'learned' }"
        @click="emit('update:activeScope', 'learned')"
      >
        <Link2 />
        <span>我的</span>
      </button>
    </div>

    <div v-if="activeScope !== 'learned'" class="sidebar-block">
      <span class="sidebar-title">分类</span>
      <button
        v-for="item in systemCategories"
        :key="item.name"
        class="sidebar-category"
        :class="{ active: selectedSystemCategory === item.name }"
        @click="emit('update:selectedSystemCategory', item.name)"
      >
        <span>{{ item.name }}</span>
        <strong>{{ item.count }}</strong>
      </button>
    </div>
  </aside>
</template>

<style scoped src="../styles/TemplateScopeSidebar.css"></style>
