<script setup lang="ts">
import { inject } from "vue";
import { appMessage as message } from "@/shared/lib/notification";

import TemplateManagerPageView from "./TemplateManagerPageView.vue";
import { useTemplateManagerRuntime } from "../model/runtime/useTemplateManagerRuntime";

const refreshShellSession = inject("refreshShellSession", async () => {});

const {
  activeScope,
  assetDrawerDisplayPack,
  assetDrawerItem,
  assetDrawerMode,
  assetDrawerOpen,
  assetPackIsLoading,
  assetPreviewHint,
  assetRegistry,
  beforeTemplateFileUpload,
  canRebuildTemplateAssets,
  cancelLearnedStyleDelete,
  clearTemplateFile,
  confirmLearnedStyleDelete,
  currentAssetDrawerModeOptions,
  filteredLearnedStyles,
  filteredSystemTemplates,
  importForm,
  importTemplateFileAction,
  importTemplateUrlAction,
  isAdmin,
  isArticleTemplateEngine,
  openAssetDrawer,
  pendingTemplateDelete,
  previewUrl,
  rebuildAssets,
  searchText,
  selectedSystemCategory,
  state,
  systemCategories,
  systemTemplateCount,
  templateFileList,
  totalTemplateCount,
  updateImportFormField,
  visibleSectionLabel,
} = useTemplateManagerRuntime({
  refreshShellSession,
  notify: message,
});
</script>

<template>
  <TemplateManagerPageView
    v-model:active-scope="activeScope"
    v-model:asset-drawer-mode="assetDrawerMode"
    v-model:asset-drawer-open="assetDrawerOpen"
    v-model:search-text="searchText"
    v-model:selected-system-category="selectedSystemCategory"
    :asset-drawer-display-pack="assetDrawerDisplayPack"
    :asset-drawer-item="assetDrawerItem"
    :asset-pack-is-loading="assetPackIsLoading"
    :asset-preview-hint="assetPreviewHint"
    :asset-registry="assetRegistry"
    :before-template-file-upload="beforeTemplateFileUpload"
    :can-rebuild-template-assets="canRebuildTemplateAssets"
    :current-asset-drawer-mode-options="currentAssetDrawerModeOptions"
    :filtered-learned-styles="filteredLearnedStyles"
    :filtered-system-templates="filteredSystemTemplates"
    :import-form="importForm"
    :is-admin="isAdmin"
    :is-article-template-engine="isArticleTemplateEngine"
    :pending-template-delete="pendingTemplateDelete"
    :preview-url="previewUrl"
    :state="state"
    :system-categories="systemCategories"
    :system-template-count="systemTemplateCount"
    :template-file-list="templateFileList"
    :total-template-count="totalTemplateCount"
    :visible-section-label="visibleSectionLabel"
    @cancel-learned-style-delete="cancelLearnedStyleDelete"
    @clear-template-file="clearTemplateFile"
    @confirm-learned-style-delete="confirmLearnedStyleDelete"
    @import-template-file="importTemplateFileAction"
    @import-template-url="importTemplateUrlAction"
    @open-asset-drawer="openAssetDrawer"
    @rebuild-assets="rebuildAssets"
    @update-import-form-field="updateImportFormField"
  />
</template>
