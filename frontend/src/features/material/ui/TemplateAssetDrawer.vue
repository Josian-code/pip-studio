<script setup lang="ts">
import { computed } from "vue";

import { TemplateAssetPackView } from "@/features/material/assets";
import { AppDrawer, AppPhonePreview, AppSegmented, AppSkeleton } from "@/shared/ui";
import type {
  TemplateAssetDrawerItem,
  TemplateAssetPack,
  TemplateAssetPackLoadingResolver,
  TemplateAssetPreviewHintResolver,
  TemplateDrawerModeOption,
  TemplateEngineResolver,
  TemplatePreviewUrlResolver,
} from "../types";

interface TemplateAssetDrawerProps {
  assetDrawerDisplayPack?: TemplateAssetPack | undefined;
  assetDrawerItem?: TemplateAssetDrawerItem | null | undefined;
  assetPackIsLoading: TemplateAssetPackLoadingResolver;
  assetPreviewHint: TemplateAssetPreviewHintResolver;
  currentAssetDrawerModeOptions?: TemplateDrawerModeOption[] | undefined;
  isArticleTemplateEngine: TemplateEngineResolver;
  mode?: string | undefined;
  open?: boolean | undefined;
  previewUrl: TemplatePreviewUrlResolver;
}

const props = withDefaults(defineProps<TemplateAssetDrawerProps>(), {
  assetDrawerDisplayPack: null,
  assetDrawerItem: null,
  currentAssetDrawerModeOptions: () => [],
  mode: "modules",
  open: false,
});

const emit = defineEmits<{
  "update:mode": [mode: unknown];
  "update:open": [open: boolean];
}>();

const drawerOpen = computed({
  get: () => props.open,
  set: (value) => emit("update:open", value),
});
</script>

<template>
  <AppDrawer v-model:open="drawerOpen" width="760" title="模板详情" placement="right">
    <div v-if="assetDrawerItem" class="asset-drawer-stack">
      <div class="asset-drawer-head">
        <strong>{{ assetDrawerItem.label }}</strong>
        <span>{{ assetDrawerItem.category || "模板组件" }}</span>
      </div>
      <AppSegmented
        class="asset-drawer-mode-switch"
        :value="mode"
        :options="currentAssetDrawerModeOptions"
        @update:value="emit('update:mode', $event)"
      />
      <div v-if="mode === 'template' && previewUrl(assetDrawerItem)" class="asset-drawer-phone-zone">
        <AppPhonePreview body-class="asset-drawer-phone-preview-body">
          <iframe class="asset-drawer-preview-frame" :src="previewUrl(assetDrawerItem)" scrolling="yes" />
        </AppPhonePreview>
      </div>
      <TemplateAssetPackView
        v-else-if="mode === 'modules' && assetDrawerDisplayPack"
        :pack="assetDrawerDisplayPack"
        empty-text="当前模板还没有提取到可复用组件。"
      />
      <AppSkeleton
        v-else-if="isArticleTemplateEngine(assetDrawerItem.engine) && assetPackIsLoading(assetDrawerItem)"
        active
        :paragraph="{ rows: 8 }"
      />
      <div v-else class="template-error">
        {{ assetPreviewHint(assetDrawerItem) }}
      </div>
    </div>
  </AppDrawer>
</template>

<style scoped src="../styles/TemplateAssetDrawer.css"></style>
