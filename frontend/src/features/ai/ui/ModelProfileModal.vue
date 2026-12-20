<script setup lang="ts">
import { computed, nextTick, ref, watch } from "vue";
import { CircleX, LoaderCircle } from "lucide-vue-next";

import { AppButton, AppForm, AppFormItem, AppInput, AppInputPassword, AppModal, AppSelect } from "@/shared/ui";
import type { ModelProviderPreset } from "../config";
import type { ModelProfilePayload } from "../api";

type ModelProfileField = "apiFormat" | "apiKey" | "apiSecret" | "baseUrl" | "model" | "name" | "provider" | "websiteUrl";

type ModelProfileModalState = {
  mode?: string | undefined;
  profile: ModelProfilePayload;
  type?: string | undefined;
};

type ModelProtocolOption = {
  label?: string | undefined;
  value?: string | number | undefined;
};

interface ModelProfileModalProps {
  fetchedModelOptions?: ModelProtocolOption[] | undefined;
  fetchingModelCatalog?: boolean | undefined;
  modal: ModelProfileModalState;
  modelCatalogOpenToken?: number | undefined;
  title?: string | undefined;
  saving?: boolean | undefined;
  protocolOptions?: ModelProtocolOption[] | undefined;
  providerPresets?: ModelProviderPreset[] | undefined;
  selectedProviderPresetKey?: string | undefined;
  testingModelKey?: string | undefined;
}

const props = withDefaults(defineProps<ModelProfileModalProps>(), {
  fetchedModelOptions: () => [],
  fetchingModelCatalog: false,
  modelCatalogOpenToken: 0,
  title: "",
  saving: false,
  protocolOptions: () => [],
  providerPresets: () => [],
  selectedProviderPresetKey: "",
  testingModelKey: "",
});

const open = defineModel("open", {
  type: Boolean,
  default: false,
});
const fields = computed(() => props.providerPresets.find(row => row.key === props.selectedProviderPresetKey)?.fields ?? []);

type ModelSelectExpose = {
  openDropdown: () => Promise<void> | void;
};

const modelSelectRef = ref<ModelSelectExpose | null>(null);

const emit = defineEmits<{
  save: [];
  cancel: [];
  "test-text-profile": [profile: ModelProfilePayload, source: "modal"];
  "cancel-model-test": [];
  "fetch-model-catalog": [];
  "select-provider-preset": [preset: ModelProviderPreset];
  "update-profile-field": [field: ModelProfileField, value: unknown];
}>();

watch(() => props.modelCatalogOpenToken, async (nextToken, previousToken) => {
  if (!open.value || !nextToken || nextToken === previousToken || !props.fetchedModelOptions.length) return;
  await nextTick();
  await modelSelectRef.value?.openDropdown();
});
</script>

<template>
  <AppModal
    v-model:open="open"
    :title="title"
    centered
    class="model-profile-modal"
    body-class="model-profile-modal-body"
    size="xl"
    @cancel="emit('cancel')"
  >
    <AppForm layout="vertical" class="model-profile-modal-form">
      <section class="model-profile-provider-panel">
        <div class="model-profile-field-label">模型厂商</div>
        <div class="model-provider-preset-grid">
          <button
            v-for="preset in providerPresets"
            :key="preset.key"
            type="button"
            class="model-provider-preset"
            :class="{ active: selectedProviderPresetKey === preset.key }"
            @click="emit('select-provider-preset', preset)"
          >
            <img :src="preset.icon" :alt="preset.label" />
            <span>{{ preset.label }}</span>
          </button>
        </div>
      </section>
      <section class="model-profile-config-panel">
        <AppFormItem v-if="fields.includes('name')" label="配置名称">
          <AppInput
            :value="modal.profile.name"
            size="large"
            autocomplete="off"
            placeholder="比如：高级策略模型 / 低成本执笔模型 / 豆包封面图"
            @update:value="emit('update-profile-field', 'name', $event)"
          />
        </AppFormItem>
        <AppFormItem v-if="fields.includes('websiteUrl')" label="官网链接">
          <AppInput
            :value="modal.profile.websiteUrl"
            size="large"
            autocomplete="off"
            autocapitalize="off"
            spellcheck="false"
            placeholder="https://platform.openai.com"
            @update:value="emit('update-profile-field', 'websiteUrl', $event)"
          />
        </AppFormItem>
        <AppFormItem v-if="fields.includes('apiFormat')" label="API 格式">
          <AppSelect
            :value="modal.profile.apiFormat || modal.profile.provider"
            size="large"
            :options="[
              { label: 'OpenAI', value: 'openai' },
              { label: 'Anthropic', value: 'anthropic' },
            ]"
            @update:value="emit('update-profile-field', 'apiFormat', $event)"
          />
        </AppFormItem>
        <AppFormItem v-if="fields.includes('baseUrl')" label="请求地址">
          <AppInput
            :value="modal.profile.baseUrl"
            size="large"
            autocomplete="off"
            autocapitalize="off"
            spellcheck="false"
            placeholder="https://api.openai.com/v1"
            @update:value="emit('update-profile-field', 'baseUrl', $event)"
          />
        </AppFormItem>
        <AppFormItem v-if="fields.includes('apiKey')" label="API Key">
          <AppInputPassword
            :value="modal.profile.apiKey"
            size="large"
            autocomplete="new-password"
            autocapitalize="off"
            spellcheck="false"
            placeholder="填写这个配置对应的 Key"
            @update:value="emit('update-profile-field', 'apiKey', $event)"
          />
        </AppFormItem>
        <AppFormItem v-if="fields.includes('model')" label="模型名称">
          <div class="model-profile-model-row">
            <AppSelect
              v-if="fetchedModelOptions.length"
              ref="modelSelectRef"
              :value="modal.profile.model"
              size="large"
              :options="fetchedModelOptions"
              placeholder="选择模型"
              @update:value="emit('update-profile-field', 'model', $event)"
            />
            <AppInput
              v-else
              :value="modal.profile.model"
              size="large"
              autocomplete="off"
              autocapitalize="off"
              spellcheck="false"
              placeholder="例如 gpt-4.1-mini"
              @update:value="emit('update-profile-field', 'model', $event)"
            />
            <AppButton
              html-type="button"
              class="model-fetch-action"
              :loading="fetchingModelCatalog"
              :disabled="!modal.profile.baseUrl || !modal.profile.apiKey"
              @click="emit('fetch-model-catalog')"
            >
              获取模型列表
            </AppButton>
          </div>
        </AppFormItem>
        <AppFormItem v-if="fields.includes('apiSecret')" label="API Secret">
          <AppInputPassword
            :value="modal.profile.apiSecret"
            size="large"
            autocomplete="new-password"
            autocapitalize="off"
            spellcheck="false"
            placeholder="填写此厂商的 API Secret"
            @update:value="emit('update-profile-field', 'apiSecret', $event)"
          />
        </AppFormItem>
      </section>
    </AppForm>

    <template #footer>
      <div class="model-profile-modal-actions">
        <AppButton
          html-type="button"
          class="model-profile-modal-action model-test-action"
          :class="{ 'is-testing': testingModelKey === 'modal-llm' }"
          :danger="testingModelKey === 'modal-llm'"
          :title="testingModelKey === 'modal-llm' ? '取消模型连通测试' : '测试模型连通'"
          @click="
            testingModelKey === 'modal-llm'
              ? emit('cancel-model-test')
              : emit('test-text-profile', modal.profile, 'modal')
          "
        >
          <template v-if="testingModelKey === 'modal-llm'" #icon>
            <span class="model-test-icon">
              <LoaderCircle class="model-test-spinner" />
              <CircleX class="model-test-cancel-icon" />
            </span>
          </template>
          <template v-if="testingModelKey === 'modal-llm'">
            <span class="model-test-running-label">测试中</span>
            <span class="model-test-cancel-label">取消测试</span>
          </template>
          <template v-else>{{ modal.type === "image" ? "测试模型目录" : "测试模型连通" }}</template>
        </AppButton>
        <AppButton html-type="button" class="model-profile-modal-action" @click="emit('cancel')"> 取消 </AppButton>
        <AppButton
          type="primary"
          html-type="button"
          class="model-profile-modal-action"
          :loading="saving"
          @click="emit('save')"
        >
          保存配置
        </AppButton>
      </div>
    </template>
  </AppModal>
</template>

<style scoped src="../styles/ModelProfileModal.css"></style>
