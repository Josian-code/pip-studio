<script setup lang="ts">
import { Search } from "lucide-vue-next";

import { AppConfirmModal, AppInput, AppWorkspaceLoading } from "@/shared/ui";
import type { TemplateItem, TemplateLibraryPayload } from "../api";
import type {
  TemplateAssetDrawerItem,
  TemplateAssetPack,
  TemplateAssetPackLoadingResolver,
  TemplateAssetPreviewHintResolver,
  TemplateBeforeUploadHandler,
  TemplateCanRebuildResolver,
  TemplateCardItem,
  TemplateCategoryDisplay,
  TemplateDrawerModeOption,
  TemplateEngineResolver,
  TemplateAssetRegistry,
  TemplateImportFormState,
  TemplateItemPreviewUrlResolver,
  TemplatePreviewUrlResolver,
  TemplateUploadListItem,
} from "../types";
import TemplateAssetDrawer from "./TemplateAssetDrawer.vue";
import TemplateCardSection from "./TemplateCardSection.vue";
import TemplateComponentStatusCard from "./TemplateComponentStatusCard.vue";
import TemplateImportPanel from "./TemplateImportPanel.vue";
import TemplateScopeSidebar from "./TemplateScopeSidebar.vue";
import TemplateStatsPanel from "./TemplateStatsPanel.vue";

type TemplatePageState = {
  deletingStyleId?: string | number | null | undefined;
  error?: string | undefined;
  importingFile?: boolean | undefined;
  importingUrl?: boolean | undefined;
  loading?: boolean | undefined;
  payload?: TemplateLibraryPayload | null | undefined;
  rebuilding?: boolean | undefined;
  rebuildingTemplateKey?: string | undefined;
};

type PendingTemplateDelete = {
  name?: string | undefined;
  open: boolean;
};

defineProps<{
  activeScope: string;
  assetDrawerDisplayPack: TemplateAssetPack;
  assetDrawerItem: TemplateAssetDrawerItem | null;
  assetDrawerMode: string;
  assetDrawerOpen: boolean;
  assetPackIsLoading: TemplateAssetPackLoadingResolver;
  assetPreviewHint: TemplateAssetPreviewHintResolver;
  assetRegistry: TemplateAssetRegistry;
  beforeTemplateFileUpload: TemplateBeforeUploadHandler;
  canRebuildTemplateAssets: TemplateCanRebuildResolver;
  currentAssetDrawerModeOptions: TemplateDrawerModeOption[];
  filteredLearnedStyles: TemplateCardItem[];
  filteredSystemTemplates: TemplateCardItem[];
  importForm: TemplateImportFormState;
  isAdmin: boolean;
  isArticleTemplateEngine: TemplateEngineResolver;
  pendingTemplateDelete: PendingTemplateDelete;
  previewUrl: TemplateItemPreviewUrlResolver & TemplatePreviewUrlResolver;
  searchText: string;
  selectedSystemCategory: string;
  state: TemplatePageState;
  systemCategories: TemplateCategoryDisplay[];
  systemTemplateCount: number;
  templateFileList: TemplateUploadListItem[];
  totalTemplateCount: number;
  visibleSectionLabel: string;
}>();

const emit = defineEmits<{
  (event: "cancel-learned-style-delete"): void;
  (event: "clear-template-file"): void;
  (event: "confirm-learned-style-delete"): void;
  (event: "import-template-file"): void;
  (event: "import-template-url"): void;
  (event: "open-asset-drawer", item: TemplateItem, mode?: string): void;
  (event: "rebuild-assets", templateKey?: string): void;
  (event: "update:activeScope", value: string): void;
  (event: "update:assetDrawerMode", value: string): void;
  (event: "update:assetDrawerOpen", value: boolean): void;
  (event: "update-import-form-field", field: "templateName" | "category" | "sourceUrl", value: unknown): void;
  (event: "update:searchText", value: string): void;
  (event: "update:selectedSystemCategory", value: string): void;
}>();

function handleDeleteConfirmOpenChange(open: boolean) {
  if (!open) {
    emit("cancel-learned-style-delete");
  }
}
</script>

<template>
  <div class="template-page">
    <div v-if="state.error" class="template-error">{{ state.error }}</div>
    <AppWorkspaceLoading v-if="state.loading && !state.payload" />

    <TemplateStatsPanel
      v-if="state.payload"
        :stats="state.payload.stats"
        :system-template-count="systemTemplateCount"
        :total-template-count="totalTemplateCount"
      />

      <section v-if="!state.loading || state.payload" class="template-top-grid" :aria-busy="state.loading">
        <TemplateImportPanel
          :before-template-file-upload="beforeTemplateFileUpload"
          :import-form="importForm"
          :state="state"
          :template-file-list="templateFileList"
          @clear-template-file="emit('clear-template-file')"
          @import-file="emit('import-template-file')"
          @import-url="emit('import-template-url')"
          @update-import-field="(field, value) => emit('update-import-form-field', field, value)"
        />

        <TemplateComponentStatusCard
          :asset-registry="assetRegistry"
          :is-admin="isAdmin"
          :state="state"
          @rebuild-assets="emit('rebuild-assets')"
        />
      </section>

      <section v-if="!state.loading || state.payload" class="template-browser" :aria-busy="state.loading">
        <TemplateScopeSidebar
          :active-scope="activeScope"
          :selected-system-category="selectedSystemCategory"
          :system-categories="systemCategories"
          @update:active-scope="emit('update:activeScope', $event)"
          @update:selected-system-category="emit('update:selectedSystemCategory', $event)"
        />

        <div class="browser-main">
          <div class="browser-toolbar">
            <div class="browser-toolbar-row">
              <div class="search-shell">
                <Search />
                <AppInput
                  :value="searchText"
                  size="large"
                  placeholder="搜索模板、分类、风格"
                  @update:value="emit('update:searchText', $event)"
                />
              </div>
            </div>
          </div>

          <TemplateCardSection
            v-if="activeScope === 'all' || activeScope === 'system'"
            :can-rebuild-template-assets="canRebuildTemplateAssets"
            :is-article-template-engine="isArticleTemplateEngine"
            :items="filteredSystemTemplates"
            :preview-url="previewUrl"
            :state="state"
            subtitle="预览原模板，查看可用组件"
            :title="visibleSectionLabel"
            @open-asset-drawer="(item, mode) => emit('open-asset-drawer', item, mode)"
            @rebuild-assets="emit('rebuild-assets', $event)"
          />

          <TemplateCardSection
            v-if="activeScope === 'learned'"
            :can-rebuild-template-assets="canRebuildTemplateAssets"
            empty-text="暂无我的模板"
            :is-article-template-engine="isArticleTemplateEngine"
            :items="filteredLearnedStyles"
            learned
            :preview-url="previewUrl"
            :state="state"
            subtitle="上传文件和参考链接生成的模板"
            title="我的模板"
            @open-asset-drawer="(item, mode) => emit('open-asset-drawer', item, mode)"
            @rebuild-assets="emit('rebuild-assets', $event)"
          />
        </div>
      </section>

    <TemplateAssetDrawer
      :open="assetDrawerOpen"
      :mode="assetDrawerMode"
      :asset-drawer-display-pack="assetDrawerDisplayPack"
      :asset-drawer-item="assetDrawerItem"
      :asset-pack-is-loading="assetPackIsLoading"
      :asset-preview-hint="assetPreviewHint"
      :current-asset-drawer-mode-options="currentAssetDrawerModeOptions"
      :is-article-template-engine="isArticleTemplateEngine"
      :preview-url="previewUrl"
      @update:open="emit('update:assetDrawerOpen', $event)"
      @update:mode="emit('update:assetDrawerMode', String($event))"
    />

    <AppConfirmModal
      :open="pendingTemplateDelete.open"
      :title="`确认删除“${pendingTemplateDelete.name || '这个模板'}”吗？`"
      description="学习快照和样式文件也会一起清理。"
      ok-text="确认删除"
      cancel-text="取消"
      :confirm-loading="Boolean(state.deletingStyleId)"
      @update:open="handleDeleteConfirmOpenChange"
      @cancel="emit('cancel-learned-style-delete')"
      @confirm="emit('confirm-learned-style-delete')"
    />
  </div>
</template>

<style scoped src="../styles/TemplateManagerPageView.css"></style>
