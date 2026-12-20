<script setup lang="ts">
import { useAssistantStore } from "@/features/agent/assistant";
import type { VNodeRef } from "vue";
import type { HomeRecord } from "../model/state";

type ContentModeOption = {
  key: string;
  label: string;
};

interface DashboardContentItem extends HomeRecord {
  id?: string | number | undefined;
  key?: string | undefined;
  title?: string | undefined;
  displayTitle?: string | undefined;
  translatedTitle?: string | undefined;
  summary?: string | undefined;
  source?: string | undefined;
  sourceTypeLabel?: string | undefined;
  statusLabel?: string | undefined;
  status?: string | undefined;
  qualityHumanizerSummary?: string | undefined;
}

type DashboardPagination = {
  hasMore?: boolean | undefined;
  total?: number | undefined;
};

type DashboardContentShowcaseProps = {
  activeEmptyDesc?: string | undefined;
  activeEmptyTitle?: string | undefined;
  activeItems?: DashboardContentItem[] | undefined;
  activeLoading?: boolean | undefined;
  activePagination?: DashboardPagination | undefined;
  contentMode?: string | undefined;
  contentModes?: ContentModeOption[] | undefined;
  ideaCardClass: (item: DashboardContentItem, index: number) => string;
  ideaCreatePath: (item: DashboardContentItem) => string;
  ideaImage: (item: DashboardContentItem) => string;
  ideaKind: (item: DashboardContentItem) => string;
  ideaMark: (item: DashboardContentItem) => string;
  ideaPath: (item: DashboardContentItem) => string;
  ideaTags: (item: DashboardContentItem) => string[];
  ideaTime: (item: DashboardContentItem) => string;
  ideaTypeLabel: (item: DashboardContentItem) => string;
  workCardClass: (item: DashboardContentItem, index: number) => string;
  workPath: (item: DashboardContentItem) => string;
  setContentLoaderRef?: VNodeRef | undefined;
  setContentSectionRef?: VNodeRef | undefined;
};

withDefaults(defineProps<DashboardContentShowcaseProps>(), {
  activeEmptyDesc: "",
  activeEmptyTitle: "",
  activeItems: () => [],
  activeLoading: false,
  activePagination: () => ({}),
  contentMode: "ideas",
  contentModes: () => [],
  setContentLoaderRef: () => {},
  setContentSectionRef: () => {},
});

const emit = defineEmits<{
  "load-more": [];
  "open-path": [path: string];
  shuffle: [];
  "update:contentMode": [mode: string];
}>();
const assistant = useAssistantStore();
function cite(item: DashboardContentItem, kind: "idea" | "work") {
  const label = item.displayTitle || item.translatedTitle || item.title || "未命名";
  const accepted = assistant.cite({ kind, label: label.slice(0, 180), id: String((kind === "work" && item.key) || item.id || label.slice(0, 100)),
    text: [label, item.summary || item.qualityHumanizerSummary].filter(Boolean).join("\n") });
  if (accepted && kind === "work" && !assistant.active.draft)
    assistant.fill("请根据这份资料，帮我继续优化这篇作品");
}
</script>

<template>
  <section :ref="setContentSectionRef" class="content-showcase" :aria-busy="activeLoading">
    <div class="content-mode-row">
      <div class="content-mode-switch" role="tablist" aria-label="内容切换">
        <button
          v-for="item in contentModes"
          :key="item.key"
          type="button"
          role="tab"
          :aria-selected="contentMode === item.key"
          :class="{ active: contentMode === item.key }"
          @click="emit('update:contentMode', item.key)"
        >
          {{ item.label }}
        </button>
      </div>
      <button
        v-if="contentMode === 'ideas'"
        class="home-btn text"
        type="button"
        :disabled="activeLoading"
        @click="emit('shuffle')"
      >
        {{ activeLoading ? "换一批中" : "换一批" }}
      </button>
      <button v-if="contentMode === 'works'" class="home-btn text" type="button" @click="emit('open-path', '/drafts')">
        看全部
      </button>
    </div>

    <div v-if="activeItems.length" class="masonry-grid" :aria-label="contentMode === 'works' ? '我的作品' : '灵感'">
      <template v-for="(item, index) in activeItems" :key="`${contentMode}-${item.key || item.id || item.title || index}`">
        <article
          v-if="contentMode === 'ideas'"
          class="idea-tile"
          :class="[ideaCardClass(item, index), ideaKind(item)]"
          role="button"
          tabindex="0"
          @click="emit('open-path', ideaPath(item))"
          @keydown.enter.self.prevent="emit('open-path', ideaPath(item))"
          @keydown.space.self.prevent="emit('open-path', ideaPath(item))"
        >
          <div class="idea-visual" aria-hidden="true">
            <img v-if="ideaImage(item)" :src="ideaImage(item)" alt="" loading="lazy" />
            <span v-else>{{ item.source || ideaMark(item) }}</span>
          </div>
          <strong>{{ item.displayTitle || item.translatedTitle || item.title }}</strong>
          <p>{{ item.summary || "可以作为今天的创作切口。" }}</p>
          <div class="idea-tile-top">
            <span v-for="tag in ideaTags(item)" :key="tag" class="tag">{{ tag }}</span>
            <span class="tag blue">{{ ideaTypeLabel(item) }}</span>
          </div>
          <div class="idea-tile-footer">
            <div class="idea-time">{{ ideaTime(item) || item.source || "热点" }}</div>
            <div class="inline idea-card-actions">
              <button class="home-btn primary" type="button" @click.stop="emit('open-path', ideaCreatePath(item))">
                去创作
              </button>
              <button class="home-btn" type="button" @click.stop="emit('open-path', ideaPath(item))">查看热点</button>
              <button class="home-btn" type="button" @click.stop="cite(item, 'idea')">引用</button>
            </div>
          </div>
        </article>

        <article
          v-else
          class="idea-tile work-tile"
          :class="workCardClass(item, index)"
          role="button"
          tabindex="0"
          @click="emit('open-path', workPath(item))"
          @keydown.enter.self.prevent="emit('open-path', workPath(item))"
          @keydown.space.self.prevent="emit('open-path', workPath(item))"
        >
          <div class="idea-tile-top">
            <span class="tag amber">{{ item.sourceTypeLabel || "内容" }}</span>
            <span class="tag">{{ item.statusLabel || item.status }}</span>
          </div>
          <div class="idea-visual work-visual" aria-hidden="true">
            <span>{{ (item.sourceTypeLabel || "作").slice(0, 1) }}</span>
          </div>
          <strong>{{ item.title }}</strong>
          <p>{{ item.summary || item.qualityHumanizerSummary || (item['isCurrentWork'] ? "打开作品查看内容。" : "已生成，可继续编辑、排版或发布。") }}</p>
          <div class="inline">
            <button class="home-btn primary" type="button" @click.stop="emit('open-path', workPath(item))">打开</button>
            <button class="home-btn" type="button" @click.stop="cite(item, 'work')">
              继续
            </button>
          </div>
        </article>
      </template>

      <button
        v-if="activePagination.hasMore"
        :ref="setContentLoaderRef"
        type="button"
        class="idea-tile load-card compact"
        :disabled="activeLoading"
        @click="emit('load-more')"
      >
        <strong>{{ activeLoading ? "正在加载" : "加载下一组" }}</strong>
        <p>已加载 {{ activeItems.length }} / {{ activePagination.total }}</p>
      </button>
    </div>

    <div v-else-if="!activeLoading" class="empty-row content-empty">
      <strong>{{ activeEmptyTitle }}</strong>
      <p>{{ activeEmptyDesc }}</p>
    </div>
  </section>
</template>
