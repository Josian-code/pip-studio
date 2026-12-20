<script setup lang="ts">
import { inject } from "vue";
import { useAssistantStore } from "@/features/agent/assistant/model";
import { AppButton, AppEmpty, AppTag } from "@/shared/ui";
import type {
  TemplateCanRebuildResolver,
  TemplateCardItem,
  TemplateCardState,
  TemplateEngineResolver,
  TemplateItemPreviewUrlResolver,
} from "../types";

const assistant = useAssistantStore();
const openAssistant = inject("openAssistant", () => {});
function citeDescription(item: TemplateCardItem) {
  const label = item.name || item.label || "模板";
  const text = [label, item.category, item.description, item.notes].filter(Boolean).join("\n");
  assistant.cite({ kind: "material", id: String(item.id || item.previewKey || label).slice(0, 128),
    label: label.slice(0, 180), text });
  openAssistant();
}

interface TemplateCardSectionProps {
  canRebuildTemplateAssets: TemplateCanRebuildResolver;
  emptyText?: string | undefined;
  isArticleTemplateEngine: TemplateEngineResolver;
  items?: TemplateCardItem[] | undefined;
  learned?: boolean | undefined;
  previewUrl: TemplateItemPreviewUrlResolver;
  state: TemplateCardState;
  subtitle?: string | undefined;
  title: string;
}

withDefaults(defineProps<TemplateCardSectionProps>(), {
  emptyText: "",
  items: () => [],
  learned: false,
  subtitle: "",
});

const emit = defineEmits<{
  "open-asset-drawer": [item: TemplateCardItem, mode: "template" | "modules"];
  "rebuild-assets": [previewKey: string];
}>();
</script>

<template>
  <div class="section-block">
    <div class="section-head">
      <h2>{{ title }}</h2>
      <span>{{ subtitle }}</span>
    </div>
    <div v-if="items.length" class="card-grid">
      <article
        v-for="item in items"
        :key="item.id"
        class="template-card"
        :class="learned ? 'learned-card' : 'theme-card'"
      >
        <div class="template-preview-shell">
          <iframe
            v-if="previewUrl(item)"
            class="template-preview-frame"
            :src="previewUrl(item)"
            loading="lazy"
            scrolling="yes"
          />
          <div v-else class="template-preview-empty">暂无预览</div>
        </div>
        <div v-if="learned" class="template-card-top">
          <strong>{{ item.name }}</strong>
          <AppTag>我的模板</AppTag>
        </div>
        <div class="template-card-body">
          <div v-if="!learned" class="template-card-top">
            <strong>{{ item.label }}</strong>
            <div class="template-tags">
              <AppTag>{{ isArticleTemplateEngine(item.engine) ? item.category : "排版模板" }}</AppTag>
            </div>
          </div>
          <p>{{ learned ? item.notes || "已保存到模板库。" : item.description || "系统模板" }}</p>
        </div>
        <div class="template-card-actions">
          <AppButton
            v-if="previewUrl(item)"
            class="card-action-btn"
            size="small"
            @click="emit('open-asset-drawer', item, 'template')"
          >
            查看原模板
          </AppButton>
          <AppButton
            class="card-action-btn"
            size="small"
            type="primary"
            @click="emit('open-asset-drawer', item, 'modules')"
          >
            查看组件
          </AppButton>
          <AppButton v-if="assistant.canWrite && (item.description || item.notes)" class="card-action-btn card-action-btn-wide"
            size="small" @click="citeDescription(item)">引用模板说明到助手</AppButton>
          <AppButton
            v-if="canRebuildTemplateAssets(item)"
            class="card-action-btn card-action-btn-wide"
            size="small"
            :loading="state.rebuildingTemplateKey === item.previewKey"
            :disabled="state.rebuilding && state.rebuildingTemplateKey !== item.previewKey"
            @click="emit('rebuild-assets', item.previewKey || '')"
          >
            提取组件
          </AppButton>
        </div>
      </article>
    </div>
    <AppEmpty v-else-if="emptyText && !state.loading" :description="emptyText" />
  </div>
</template>

<style scoped src="../styles/TemplateCardSection.css"></style>
