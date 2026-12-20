<script setup lang="ts">
import { computed, onMounted } from "vue";

import { AppAlert, AppConfirmModal } from "@/shared/ui";
import { useModelSettingsRuntime } from "../model/runtime/useModelSettingsRuntime";
import type { ModelSettingType } from "../config";
import ModelProfileModal from "./ModelProfileModal.vue";
import ModelSettingsPanel from "./ModelSettingsPanel.vue";

type NotifyMethod = (content: string) => unknown;

type ModelSettingsSectionNotify = {
  error: NotifyMethod;
  info?: NotifyMethod | undefined;
  success: NotifyMethod;
  warning: NotifyMethod;
};

const props = withDefaults(
  defineProps<{
    notify?: ModelSettingsSectionNotify | undefined;
    modelType?: ModelSettingType | undefined;
    refreshShellSession?: (() => Promise<unknown> | unknown) | undefined;
    workspaceId?: string | number | null | undefined;
  }>(),
  {
    modelType: "llm",
    notify: undefined,
    refreshShellSession: undefined,
    workspaceId: null,
  }
);

const emit = defineEmits<{
  "change-model-type": [modelType: ModelSettingType];
  "text-model-changed": [];
}>();

const {
  cancelModelProfileDelete,
  cancelModelTest,
  closeModelModal,
  confirmModelProfileDelete,
  deleteModelProfile,
  duplicateModelProfile,
  error,
  fetchedModelOptions,
  fetchingModelCatalog,
  fetchModalModelCatalog,
  imageProtocolOptions,
  loadModelProfiles,
  loading,
  modelModal,
  modelModalProviderPresets,
  providerCatalog,
  modelModalProtocolOptions,
  modelModalTitle,
  modelCatalogOpenToken,
  modelState,
  openModelProfile,
  pendingModelDelete,
  protocolOptions,
  reorderModelProfiles,
  saveModelProfile,
  saving,
  selectProviderPreset,
  selectedProviderPresetKey,
  setActiveModelProfile,
  setLlmRoleProfile,
  testingModelKey,
  testTextModelProfile,
  updateModelModalProfileField,
} = useModelSettingsRuntime({
  notify: props.notify,
  refreshShellSession: props.refreshShellSession,
  onProfilesSaved: () => emit("text-model-changed"),
  workspaceId: props.workspaceId,
});

const pendingModelDeleteName = computed(() => {
  const profiles = pendingModelDelete.type === "image" ? modelState.imageProfiles : modelState.llmProfiles;
  const profile = profiles.find((item) => item.id === pendingModelDelete.profileId);
  return profile?.name || profile?.model || "";
});

onMounted(loadModelProfiles);
</script>

<template>
  <section class="settings-section settings-section-ai" :aria-busy="loading">
    <AppAlert v-if="error" type="error" show-icon :message="error" />
    <ModelSettingsPanel
        :workspace-id="workspaceId"
        :catalog="providerCatalog"
        v-model:strategy-llm-profile-id="modelState.strategyLlmProfileId"
        v-model:executor-llm-profile-id="modelState.executorLlmProfileId"
        :llm-profiles="modelState.llmProfiles"
        :image-profiles="modelState.imageProfiles"
        :active-llm-profile-id="modelState.activeLlmProfileId"
        :active-image-profile-id="modelState.activeImageProfileId"
        :saving="saving"
        :testing-model-key="testingModelKey"
        :protocol-options="protocolOptions"
        :image-protocol-options="imageProtocolOptions"
        :initial-model-type="modelType"
        @open-profile="openModelProfile"
        @set-llm-role="setLlmRoleProfile"
        @test-text-profile="testTextModelProfile"
        @cancel-model-test="cancelModelTest"
        @delete-profile="deleteModelProfile"
        @duplicate-profile="duplicateModelProfile"
        @reorder-profiles="reorderModelProfiles"
        @set-active-profile="setActiveModelProfile"
        @change-model-type="emit('change-model-type', $event)"
        @text-model-changed="emit('text-model-changed')"
    />

    <ModelProfileModal
        v-model:open="modelModal.open"
        :modal="modelModal"
        :title="modelModalTitle"
        :fetched-model-options="fetchedModelOptions"
        :fetching-model-catalog="fetchingModelCatalog"
        :saving="saving"
        :protocol-options="modelModalProtocolOptions"
        :provider-presets="modelModalProviderPresets"
        :selected-provider-preset-key="selectedProviderPresetKey"
        :testing-model-key="testingModelKey"
        :model-catalog-open-token="modelCatalogOpenToken"
        @save="saveModelProfile"
        @cancel="closeModelModal"
        @fetch-model-catalog="fetchModalModelCatalog"
        @test-text-profile="testTextModelProfile"
        @cancel-model-test="cancelModelTest"
        @select-provider-preset="selectProviderPreset"
        @update-profile-field="updateModelModalProfileField"
    />

    <AppConfirmModal
        v-model:open="pendingModelDelete.open"
        title="删除模型配置？"
        description="删除后会自动切换到剩余配置，已生成内容不受影响。"
        ok-text="确认删除"
        cancel-text="取消"
        :target="pendingModelDeleteName"
        target-label="模型配置"
        :confirm-loading="saving"
        @cancel="cancelModelProfileDelete"
        @confirm="confirmModelProfileDelete"
    />
  </section>
</template>
