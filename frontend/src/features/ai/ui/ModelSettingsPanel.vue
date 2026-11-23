<script setup lang="ts">
import { computed, ref, watch } from "vue";
import { CircleX, Copy, FlaskConical, HelpCircle, LoaderCircle, Mic2, Pencil, Plus, Trash2, Video } from "lucide-vue-next";

import { AppButton, AppSelect, AppTag, AppTooltip } from "@/shared/ui";
import ModelProfileCard from "./ModelProfileCard.vue";
import { MODEL_SETTING_TYPES, modelSettingTypeMeta, normalizeModelSettingType, providerForProfile, type ModelProviderPreset } from "../config";
import { profileBaseUrlLabel } from "../lib/modelProfiles";
import type { ModelSettingType } from "../config";
import type { ModelProfilePayload } from "../api";

type LlmRole = "strategy" | "executor";

type SelectOption = {
  label?: string | undefined;
  value?: string | number | undefined;
};

type ModelProfile = ModelProfilePayload;
type ModelProfileType = "llm" | "image";

const strategyLlmProfileId = defineModel("strategyLlmProfileId", {
  type: String,
  default: "",
});
const executorLlmProfileId = defineModel("executorLlmProfileId", {
  type: String,
  default: "",
});

interface ModelSettingsPanelProps {
  catalog?: ModelProviderPreset[];
  activeLlmProfileId?: string | undefined;
  activeImageProfileId?: string | undefined;
  imageProfiles?: ModelProfile[] | undefined;
  initialModelType?: ModelSettingType | undefined;
  llmProfiles?: ModelProfile[] | undefined;
  saving?: boolean | undefined;
  testingModelKey?: string | undefined;
  protocolOptions?: SelectOption[] | undefined;
  imageProtocolOptions?: SelectOption[] | undefined;
}

const props = withDefaults(defineProps<ModelSettingsPanelProps>(), {
  catalog: () => [],
  activeLlmProfileId: "",
  activeImageProfileId: "",
  imageProfiles: () => [],
  initialModelType: "llm",
  llmProfiles: () => [],
  saving: false,
  testingModelKey: "",
  protocolOptions: () => [],
  imageProtocolOptions: () => [],
});

const emit = defineEmits<{
  "open-profile": [type: ModelProfileType, profile?: ModelProfile];
  "set-llm-role": [role: LlmRole, profileId: string];
  "test-text-profile": [profile: ModelProfile];
  "cancel-model-test": [];
  "delete-profile": [type: ModelProfileType, profileId: string];
  "duplicate-profile": [type: ModelProfileType, profile: ModelProfile];
  "reorder-profiles": [type: ModelProfileType, profileIds: string[]];
  "set-active-profile": [type: "image", profileId: string];
  "change-model-type": [modelType: ModelSettingType];
}>();

const activeModelType = ref<ModelSettingType>(normalizeModelSettingType(props.initialModelType));
const draggedProfileKey = ref("");
const dragOverProfileKey = ref("");

const llmProfileOptions = computed(() =>
  props.llmProfiles.map((item) => ({
    label: `${item.name || item.model || "未命名模型"} / ${item.model || "未填写模型"}`,
    value: item.id,
  }))
);
const activeImageProfile = computed(
  () => props.imageProfiles.find((item) => item.id === props.activeImageProfileId) || props.imageProfiles[0] || null
);
const imageProfileOptions = computed(() =>
  props.imageProfiles.map((item) => ({
    label: `${item.name || item.model || "未命名模型"} / ${item.model || "未填写模型"}`,
    value: item.id,
  }))
);
const activeImageSelectionId = computed(() => props.activeImageProfileId || activeImageProfile.value?.id || "");
const activeModelTypeMeta = computed(() => modelSettingTypeMeta(activeModelType.value));

function optionLabel(options: SelectOption[], value: unknown): string {
  return String(options.find((item) => item.value === value)?.label || value || "未选择");
}

function handleLlmRoleChange(role: LlmRole, profileId: unknown) {
  if (!profileId) return;
  emit("set-llm-role", role, String(profileId));
}

function handleImageProfileChange(profileId: unknown) {
  if (!profileId) return;
  emit("set-active-profile", "image", String(profileId));
}

function changeModelType(modelType: ModelSettingType): void {
  if (activeModelType.value === modelType) return;
  activeModelType.value = modelType;
  emit("change-model-type", modelType);
}

function deleteProfile(type: ModelProfileType, profileId: unknown): void {
  if (!profileId) return;
  emit("delete-profile", type, String(profileId));
}

function modelProfileKey(type: ModelProfileType, profile: ModelProfile): string {
  return String(profile.id || `${type}:${profile.provider || ""}:${profile.name || ""}:${profile.model || ""}`);
}

function profilesByType(type: ModelProfileType): ModelProfile[] {
  return type === "llm" ? props.llmProfiles : props.imageProfiles;
}

function reorderProfiles(type: ModelProfileType, sourceKey: string, targetKey: string): void {
  if (!sourceKey || !targetKey || sourceKey === targetKey) return;
  const profiles = profilesByType(type);
  const nextProfiles = [...profiles];
  const sourceIndex = nextProfiles.findIndex((item) => modelProfileKey(type, item) === sourceKey);
  const targetIndex = nextProfiles.findIndex((item) => modelProfileKey(type, item) === targetKey);
  if (sourceIndex < 0 || targetIndex < 0) return;

  const [movedProfile] = nextProfiles.splice(sourceIndex, 1);
  if (!movedProfile) return;
  nextProfiles.splice(targetIndex, 0, movedProfile);

  const orderedProfileIds = nextProfiles.map((item) => String(item.id || "")).filter(Boolean);
  if (orderedProfileIds.length !== nextProfiles.length) return;
  emit("reorder-profiles", type, orderedProfileIds);
}

function handleProfileDragStart(event: DragEvent, type: ModelProfileType, profile: ModelProfile): void {
  if (props.saving) return;
  const key = modelProfileKey(type, profile);
  draggedProfileKey.value = key;
  event.dataTransfer?.setData("text/plain", key);
  if (event.dataTransfer) {
    event.dataTransfer.effectAllowed = "move";
  }
}

function handleProfileDragOver(event: DragEvent, type: ModelProfileType, profile: ModelProfile): void {
  if (!draggedProfileKey.value || props.saving) return;
  const key = modelProfileKey(type, profile);
  if (key === draggedProfileKey.value) return;
  event.preventDefault();
  dragOverProfileKey.value = key;
  if (event.dataTransfer) {
    event.dataTransfer.dropEffect = "move";
  }
}

function handleProfileDrop(event: DragEvent, type: ModelProfileType, profile: ModelProfile): void {
  event.preventDefault();
  const sourceKey = event.dataTransfer?.getData("text/plain") || draggedProfileKey.value;
  reorderProfiles(type, sourceKey, modelProfileKey(type, profile));
  handleProfileDragEnd();
}

function handleProfileDragEnd(): void {
  draggedProfileKey.value = "";
  dragOverProfileKey.value = "";
}

watch(
  () => props.initialModelType,
  (nextType) => {
    activeModelType.value = normalizeModelSettingType(nextType);
  }
);
</script>

<template>
  <div class="settings-model-config-layout">
    <div class="model-settings-topbar studio-workspace-tabbar">
      <nav class="model-settings-tabs studio-workspace-tabs" aria-label="模型类型">
        <button
          v-for="item in MODEL_SETTING_TYPES"
          :key="item.value"
          type="button"
          :class="{ active: activeModelType === item.value }"
          :aria-current="activeModelType === item.value ? 'page' : undefined"
          @click="changeModelType(item.value)"
        >
          <span class="studio-workspace-tab-label">{{ item.label }}</span>
        </button>
      </nav>
    </div>

    <header class="model-workspace-header">
      <div>
        <h2>{{ activeModelTypeMeta.label }}</h2>
        <p>{{ activeModelTypeMeta.description }}</p>
      </div>
    </header>

    <section class="model-config-content">
      <template v-if="activeModelType === 'llm'">
        <section class="settings-model-panel settings-model-library-panel">
          <div class="model-role-grid">
            <section class="model-role-card">
              <div class="model-role-summary">
                <div class="model-role-title">
                  <span class="model-role-label">策略模型</span>
                  <AppTooltip
                    title="用于写作规划、标题策略、AI 味检测、修改指导书、P 级验收和全文复检。"
                    placement="top-start"
                  >
                    <button type="button" class="model-role-help" aria-label="策略模型说明">
                      <HelpCircle />
                    </button>
                  </AppTooltip>
                </div>
              </div>
              <AppSelect
                v-model:value="strategyLlmProfileId"
                size="large"
                :options="llmProfileOptions"
                :disabled="saving || !llmProfileOptions.length"
                @change="(profileId) => handleLlmRoleChange('strategy', profileId)"
              />
            </section>
            <section class="model-role-card">
              <div class="model-role-summary">
                <div class="model-role-title">
                  <span class="model-role-label">执笔模型</span>
                  <AppTooltip
                    title="用于正文落笔、文件生成和普通段落改写；高风险复检仍由策略模型处理。"
                    placement="top-start"
                  >
                    <button type="button" class="model-role-help" aria-label="执笔模型说明">
                      <HelpCircle />
                    </button>
                  </AppTooltip>
                </div>
              </div>
              <AppSelect
                v-model:value="executorLlmProfileId"
                size="large"
                :options="llmProfileOptions"
                :disabled="saving || !llmProfileOptions.length"
                @change="(profileId) => handleLlmRoleChange('executor', profileId)"
              />
            </section>
          </div>

          <div class="model-card-grid">
            <ModelProfileCard
              v-for="profile in llmProfiles"
              :preset="providerForProfile(catalog, 'llm', profile)"
              :key="profile.id || profile.model || profile.name || `llm-${profile.provider || 'profile'}`"
              :profile="profile"
              :provider-label="optionLabel(protocolOptions, profile.provider)"
              :base-url-label="String(profileBaseUrlLabel(profile))"
              :active="profile.id === strategyLlmProfileId || profile.id === executorLlmProfileId"
              :draggable="!saving"
              :dragging="draggedProfileKey === modelProfileKey('llm', profile)"
              :drop-target="dragOverProfileKey === modelProfileKey('llm', profile)"
              @open="emit('open-profile', 'llm', profile)"
              @dragstart="handleProfileDragStart($event, 'llm', profile)"
              @dragover="handleProfileDragOver($event, 'llm', profile)"
              @drop="handleProfileDrop($event, 'llm', profile)"
              @dragend="handleProfileDragEnd"
            >
              <template #badges>
                <AppTag
                  v-if="profile.id === strategyLlmProfileId"
                  color="purple"
                  class="model-profile-role-tag model-profile-role-tag--strategy"
                >
                  策略
                </AppTag>
                <AppTag
                  v-if="profile.id === executorLlmProfileId"
                  color="blue"
                  class="model-profile-role-tag model-profile-role-tag--executor"
                >
                  执笔
                </AppTag>
              </template>
              <template #actions>
                <AppTooltip
                  :title="testingModelKey === profile.id ? '取消测试' : '测试模型'"
                  placement="top"
                >
                  <AppButton
                    type="link"
                    size="small"
                    class="studio-action-icon model-test-action"
                    :class="[
                      testingModelKey === profile.id ? 'studio-action-icon--danger' : 'studio-action-icon--test',
                      { 'is-testing': testingModelKey === profile.id },
                    ]"
                    :danger="testingModelKey === profile.id"
                    :aria-label="testingModelKey === profile.id ? '取消测试' : '测试模型'"
                    @click="
                      testingModelKey === profile.id ? emit('cancel-model-test') : emit('test-text-profile', profile)
                    "
                  >
                    <template #icon>
                      <span v-if="testingModelKey === profile.id" class="model-test-icon">
                        <LoaderCircle class="model-test-spinner" />
                        <CircleX class="model-test-cancel-icon" />
                      </span>
                      <FlaskConical v-else />
                    </template>
                  </AppButton>
                </AppTooltip>
                <AppTooltip title="复制配置" placement="top">
                  <AppButton
                    type="link"
                    size="small"
                    class="studio-action-icon studio-action-icon--copy model-card-copy-action"
                    aria-label="复制配置"
                    @click="emit('duplicate-profile', 'llm', profile)"
                  >
                    <template #icon>
                      <Copy />
                    </template>
                  </AppButton>
                </AppTooltip>
                <AppTooltip title="编辑配置" placement="top">
                  <AppButton
                    type="link"
                    size="small"
                    class="studio-action-icon studio-action-icon--edit model-card-edit-action"
                    aria-label="编辑配置"
                    @click="emit('open-profile', 'llm', profile)"
                  >
                    <template #icon>
                      <Pencil />
                    </template>
                  </AppButton>
                </AppTooltip>
                <AppTooltip title="删除配置" placement="top">
                  <AppButton
                    type="link"
                    danger
                    size="small"
                    class="studio-action-icon studio-action-icon--danger model-card-delete-action"
                    aria-label="删除配置"
                    @click="deleteProfile('llm', profile.id)"
                  >
                    <template #icon>
                      <Trash2 />
                    </template>
                  </AppButton>
                </AppTooltip>
              </template>
            </ModelProfileCard>

            <button type="button" class="model-profile-add-card" @click="emit('open-profile', 'llm')">
              <Plus />
              <strong>添加文本模型</strong>
              <span>比如高级策略模型、低成本执笔模型和备用模型分开管理。</span>
            </button>
          </div>
        </section>
      </template>

      <template v-else-if="activeModelType === 'image'">
        <section class="settings-model-panel settings-model-library-panel">
          <div class="model-role-grid model-role-grid--single">
            <section class="model-role-card">
              <div>
                <span class="model-role-label">当前图片模型</span>
                <strong>{{ activeImageProfile?.name || "未配置" }}</strong>
                <small>{{
                  activeImageProfile
                    ? `${optionLabel(imageProtocolOptions, activeImageProfile.provider)} / ${activeImageProfile.model}`
                    : "生成图片前需要先配置可用 API Key"
                }}</small>
              </div>
              <AppSelect
                :value="activeImageSelectionId"
                size="large"
                :options="imageProfileOptions"
                :disabled="saving || !imageProfileOptions.length"
                @change="handleImageProfileChange"
              />
            </section>
          </div>

          <div class="model-card-grid">
            <ModelProfileCard
              v-for="profile in imageProfiles"
              :preset="providerForProfile(catalog, 'image', profile)"
              :key="profile.id || profile.model || profile.name || `image-${profile.provider || 'profile'}`"
              :profile="profile"
              :provider-label="optionLabel(imageProtocolOptions, profile.provider)"
              :base-url-label="String(profileBaseUrlLabel(profile))"
              :active="profile.id === activeImageProfileId"
              :draggable="!saving"
              :dragging="draggedProfileKey === modelProfileKey('image', profile)"
              :drop-target="dragOverProfileKey === modelProfileKey('image', profile)"
              @open="emit('open-profile', 'image', profile)"
              @dragstart="handleProfileDragStart($event, 'image', profile)"
              @dragover="handleProfileDragOver($event, 'image', profile)"
              @drop="handleProfileDrop($event, 'image', profile)"
              @dragend="handleProfileDragEnd"
            >
              <template #badges>
                <AppTag
                  v-if="profile.id === activeImageProfileId"
                  color="green"
                  class="model-profile-role-tag model-profile-role-tag--current"
                >
                  当前使用
                </AppTag>
              </template>
              <template #actions>
                <AppTooltip title="复制配置" placement="top">
                  <AppButton
                    type="link"
                    size="small"
                    class="studio-action-icon studio-action-icon--copy model-card-copy-action"
                    aria-label="复制配置"
                    @click="emit('duplicate-profile', 'image', profile)"
                  >
                    <template #icon>
                      <Copy />
                    </template>
                  </AppButton>
                </AppTooltip>
                <AppTooltip title="编辑配置" placement="top">
                  <AppButton
                    type="link"
                    size="small"
                    class="studio-action-icon studio-action-icon--edit model-card-edit-action"
                    aria-label="编辑配置"
                    @click="emit('open-profile', 'image', profile)"
                  >
                    <template #icon>
                      <Pencil />
                    </template>
                  </AppButton>
                </AppTooltip>
                <AppTooltip title="删除配置" placement="top">
                  <AppButton
                    type="link"
                    danger
                    size="small"
                    class="studio-action-icon studio-action-icon--danger model-card-delete-action"
                    aria-label="删除配置"
                    @click="deleteProfile('image', profile.id)"
                  >
                    <template #icon>
                      <Trash2 />
                    </template>
                  </AppButton>
                </AppTooltip>
              </template>
            </ModelProfileCard>

            <button type="button" class="model-profile-add-card" @click="emit('open-profile', 'image')">
              <Plus />
              <strong>添加图片模型</strong>
              <span>OpenAI、豆包或兼容图片服务可以分开维护。</span>
            </button>
          </div>
        </section>
      </template>

      <template v-else-if="activeModelType === 'video'">
        <section class="settings-model-panel settings-model-library-panel">
          <div class="model-empty-config">
            <Video />
            <strong>暂无视频模型配置</strong>
            <span>当前版本还没有视频生成链路，先保留入口和布局。</span>
          </div>
        </section>
      </template>

      <template v-else>
        <section class="settings-model-panel settings-model-library-panel">
          <div class="model-empty-config">
            <Mic2 />
            <strong>暂无音频模型配置</strong>
            <span>当前版本还没有音频生成链路，先保留入口和布局。</span>
          </div>
        </section>
      </template>
    </section>
  </div>
</template>

<style scoped src="../styles/ModelSettingsPanel.css"></style>
