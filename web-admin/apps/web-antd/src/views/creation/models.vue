<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { Page } from '@vben/common-ui';
import {
  AutoComplete,
  Button,
  Input,
  InputPassword,
  Modal,
  Popconfirm,
  Select,
  message,
} from 'ant-design-vue';
import { requestClient } from '#/api/request';
import {
  types,
  labels,
  type Provider,
  type ModelType,
} from '#/features/ai/api/model-providers';
import type {
  ManagedImagePriceSpec,
  ManagedTextPriceSpec,
} from '#/features/ai/api/managed-model.api';
import { getPipAssetUrl } from '#/lib/pip-entry';

interface Profile {
  revision: string;
  providerKey: string;
  name: string;
  websiteUrl: string;
  apiFormat: string;
  baseUrl: string;
  model: string;
  status: 'empty' | 'legacy' | 'stored' | 'needs_price' | 'ready';
  textPrice: ManagedTextPriceSpec | null;
  imagePrice: ManagedImagePriceSpec | null;
}
const statusLabels = {
  empty: '未配置',
  legacy: '原有默认模型',
  stored: '已保存 · 暂不支持系统生成',
  needs_price: '已保存 · 待设置调用额度',
  ready: '已配置',
};
const profiles = ref<Partial<Record<ModelType, Profile>>>({}),
  providers = ref<Provider[]>([]),
  active = ref<ModelType>(),
  pricing = ref(false),
  saving = ref(false),
  search = ref('');
const blank = () => ({
  providerKey: '',
  name: '',
  websiteUrl: '',
  apiFormat: 'openai',
  baseUrl: '',
  apiKey: '',
  apiSecret: '',
  model: '',
});
const draft = ref(blank());
const current = computed(() =>
  active.value ? profiles.value[active.value] : undefined,
);
const candidates = computed(() =>
  providers.value.filter((p) => p.type === active.value),
);
const provider = computed(() =>
  candidates.value.find((p) => p.key === draft.value.providerKey),
);
const filtered = computed(() =>
  candidates.value.filter((p) =>
    (p.label + ' ' + p.key)
      .toLowerCase()
      .includes(search.value.trim().toLowerCase()),
  ),
);
const keepKey = computed(
  () =>
    !!current.value?.providerKey &&
    current.value.providerKey === draft.value.providerKey &&
    current.value.baseUrl === draft.value.baseUrl.trim() &&
    current.value.apiFormat === draft.value.apiFormat,
);
const imagePrice = ref(''),
  inputPrice = ref(''),
  outputPrice = ref(''),
  maxPrice = ref('');
const modelOptions = ref<{ value: string }[]>([]),
  fetching = ref(false);
const key = ref(''),
  configured = ref(false),
  detectorReady = ref(false),
  savingKey = ref(false);
const url = (type: ModelType) => `/ai/admin/modelDefault/${type}`;
const listProviders = async () =>
  (await requestClient.get<Provider[]>('/ai/providers')).map((p) => ({
    ...p,
    key: p.bindingKey ?? p.key,
  }));
const logo = (p: Provider) => getPipAssetUrl(p.icon, import.meta.env.BASE_URL);
const nameOf = (type?: ModelType) =>
  types.find((t) => t.value === type)?.label + '模型';
function choose(p: Provider) {
  draft.value = {
    ...blank(),
    providerKey: p.key,
    name: p.label,
    websiteUrl: p.websiteUrl,
    apiFormat: p.apiFormat,
    baseUrl: p.baseUrl,
    model: p.model,
  };
  modelOptions.value = [];
}
async function open(type: ModelType, priceOnly = false) {
  const [catalog, state] = await Promise.all([
    listProviders(),
    requestClient.get<Profile>(url(type)),
  ]);
  providers.value = catalog;
  profiles.value[type] = state;
  active.value = type;
  pricing.value =
    priceOnly && candidates.value.some((p) => p.key === state.providerKey);
  search.value = '';
  modelOptions.value = [];
  const preset =
    candidates.value.find((p) => p.key === state.providerKey) ??
    (state.providerKey ? undefined : candidates.value[0]);
  if (preset) choose(preset);
  else draft.value = blank();
  if (preset && state.providerKey === preset.key) {
    for (const k of [
      'name',
      'websiteUrl',
      'apiFormat',
      'baseUrl',
      'model',
    ] as const)
      if (preset.fields.includes(k)) draft.value[k] = state[k];
  }
  inputPrice.value = state.textPrice?.inputUnitsPerMillion ?? '';
  outputPrice.value = state.textPrice?.outputUnitsPerMillion ?? '';
  maxPrice.value = state.textPrice?.maximumQuotaUnits ?? '';
  imagePrice.value = state.imagePrice?.quotaUnitsPerImage ?? '';
}
const testing = ref(false);
async function testConnection() {
  const type = active.value;
  if (!type || !current.value || testing.value) return;
  testing.value = true;
  try {
    const result = await requestClient.post<{ message: string }>(
      `/ai/admin/modelDefault/${type}/test`,
      { ...draft.value, revision: current.value.revision },
    );
    if (type === active.value) message.success(result.message);
  } finally {
    testing.value = false;
  }
}
async function fetchModels() {
  const snapshot = { ...draft.value };
  const { baseUrl, apiKey, apiFormat } = snapshot;
  fetching.value = true;
  try {
    const list = await requestClient.post<{ id: string }[]>(
      '/ai/modelProfile/models',
      {
        baseUrl,
        apiKey,
        apiFormat,
        modelsUrl:
          provider.value?.baseUrl === baseUrl ? provider.value.modelsUrl : '',
      },
    );
    if (
      active.value &&
      draft.value.providerKey === snapshot.providerKey &&
      draft.value.baseUrl === baseUrl &&
      draft.value.apiKey === apiKey
    ) {
      modelOptions.value = list.map((m) => ({ value: m.id }));
      if (!list.length) message.info('厂商未返回模型，可手动填写');
    }
  } finally {
    fetching.value = false;
  }
}
async function save() {
  const type = active.value,
    old = current.value,
    p = provider.value;
  if (!type || !old || !p || saving.value) return;
  if (
    !draft.value.model.trim() ||
    !draft.value.baseUrl.trim() ||
    (!keepKey.value &&
      (!draft.value.apiKey.trim() ||
        (p.fields.includes('apiSecret') && !draft.value.apiSecret.trim())))
  ) {
    message.warning('请填写请求地址、模型名称和厂商密钥');
    return;
  }
  const sameModel = keepKey.value && draft.value.model.trim() === old.model;
  let textPrice = sameModel ? old.textPrice : null,
    image = sameModel ? old.imagePrice : null;
  if (pricing.value) {
    if (type === 'llm') {
      if (
        ![inputPrice.value, outputPrice.value, maxPrice.value].every((n) =>
          /^\d+(\.\d+)?$/.test(n.trim()),
        )
      ) {
        message.warning('请填写有效的调用额度');
        return;
      }
      textPrice = {
        schemaVersion: 1,
        inputUnitsPerMillion: inputPrice.value,
        outputUnitsPerMillion: outputPrice.value,
        maximumQuotaUnits: maxPrice.value,
        cachedInputUnitsPerMillion:
          old.textPrice?.cachedInputUnitsPerMillion ?? null,
        responseModels: old.textPrice?.responseModels ?? [draft.value.model],
      };
    } else {
      if (!/^\d+(\.\d+)?$/.test(imagePrice.value.trim())) {
        message.warning('请填写单张图片额度');
        return;
      }
      image = {
        ...(old.imagePrice ?? { schemaVersion: 1 }),
        quotaUnitsPerImage: imagePrice.value,
      };
    }
  }
  saving.value = true;
  try {
    profiles.value[type] = await requestClient.post<Profile>(url(type), {
      ...draft.value,
      revision: old.revision,
      textPrice,
      imagePrice: image,
    });
    active.value = undefined;
    draft.value = blank();
    message.success('默认模型已保存');
  } finally {
    saving.value = false;
  }
}
async function clear(type: ModelType) {
  const old = profiles.value[type];
  if (!old || saving.value) return;
  saving.value = true;
  try {
    profiles.value[type] = await requestClient.post<Profile>(url(type), {
      revision: old.revision,
      clear: true,
    });
    message.success('已清除默认模型');
  } finally {
    saving.value = false;
  }
}
async function loadDetector() {
  configured.value = (
    await requestClient.get<{ configured: boolean }>('/ai/admin/detector')
  ).configured;
  detectorReady.value = true;
}
async function saveKey() {
  savingKey.value = true;
  try {
    await requestClient.post('/ai/admin/detector', {
      apiKey: key.value.trim(),
    });
    key.value = '';
    await loadDetector();
    message.success('检测密钥已保存');
  } finally {
    savingKey.value = false;
  }
}
onMounted(() =>
  Promise.all([
    loadDetector(),
    listProviders().then((rows) => {
      providers.value = rows;
    }),
    ...types.map(async (t) => {
      profiles.value[t.value] = await requestClient.get<Profile>(url(t.value));
    }),
  ]),
);
</script>
<template>
  <div class="h-full">
    <Page title="系统配置"
      ><div class="rounded-md bg-background px-6 py-5">
        <h2 class="mb-4 text-base font-semibold">系统默认模型</h2>
        <div
          v-for="{ value: type, label } in types"
          :key="type"
          class="setting-row"
        >
          <strong>{{ label }}模型</strong>
          <div class="flex items-center gap-2">
            <template
              v-for="p in providers.filter(
                (p) => p.type === type && p.key === profiles[type]?.providerKey,
              )"
              :key="p.key"
              ><img
                class="h-7 w-7 object-contain"
                :src="logo(p)"
                alt=""
              /><span>{{ p.label }}</span
              ><span>·</span></template
            ><span>{{ profiles[type]?.model }}</span
            ><span class="text-muted-foreground">{{
              profiles[type] ? statusLabels[profiles[type]!.status] : '加载中'
            }}</span>
          </div>
          <div class="flex flex-wrap gap-2">
            <Button :disabled="!profiles[type] || saving" @click="open(type)"
              >配置模型</Button
            ><Button
              v-if="
                profiles[type]?.status === 'needs_price' ||
                profiles[type]?.status === 'ready'
              "
              @click="open(type, true)"
              >调用额度</Button
            ><Popconfirm
              v-if="profiles[type] && profiles[type]?.status !== 'empty'"
              title="清除该系统默认模型？"
              @confirm="clear(type)"
              ><Button type="link" danger>清除</Button></Popconfirm
            >
          </div>
        </div>
        <h2 class="mb-2 mt-7 text-base font-semibold">AI 检测</h2>
        <div class="setting-row">
          <label for="zhuque-key">腾讯朱雀 API Key</label
          ><InputPassword
            id="zhuque-key"
            v-model:value="key"
            autocomplete="new-password"
            :placeholder="
              configured ? '已配置，输入新 Key 可更换' : '输入 API Key'
            "
          />
          <div>
            <Button
              type="primary"
              :loading="savingKey"
              :disabled="!detectorReady || !key.trim()"
              @click="saveKey"
              >保存</Button
            >
          </div>
        </div>
      </div></Page
    >
    <Modal
      :open="!!active"
      :title="`${nameOf(active)} · ${pricing ? '调用额度' : '配置模型'}`"
      :width="pricing ? 440 : 900"
      :confirm-loading="saving"
      :ok-button-props="{ disabled: !provider }"
      ok-text="保存"
      :mask-closable="!saving"
      @cancel="!saving && ((active = undefined), (draft = blank()))"
      @ok="save"
    >
      <div v-if="pricing" class="grid gap-4 py-4">
        <strong>{{ provider?.label }} · {{ draft.model }}</strong
        ><template v-if="active === 'llm'"
          ><label
            >输入额度 / 百万 token<Input v-model:value="inputPrice" /></label
          ><label
            >输出额度 / 百万 token<Input v-model:value="outputPrice" /></label
          ><label
            >单步额度上限<Input v-model:value="maxPrice" /></label></template
        ><label v-else>单张图片额度<Input v-model:value="imagePrice" /></label>
      </div>
      <div v-else class="model-dialog">
        <section>
          <strong>模型厂商</strong
          ><Input
            v-model:value="search"
            class="my-3"
            placeholder="搜索厂商"
            allow-clear
          />
          <div class="vendor-list">
            <button
              v-for="p in filtered"
              :key="p.key"
              type="button"
              :aria-pressed="p.key === draft.providerKey"
              @click="p.key !== draft.providerKey && choose(p)"
            >
              <img :src="logo(p)" alt="" />{{ p.label }}</button
            ><span v-if="!filtered.length">暂无匹配厂商</span>
          </div>
        </section>
        <section v-if="provider" class="grid content-start gap-4">
          <template v-for="field in provider.fields" :key="field"
            ><label v-if="field === 'apiKey' || field === 'apiSecret'"
              >{{ labels[field]
              }}<InputPassword
                v-model:value="draft[field]"
                autocomplete="new-password"
                :placeholder="
                  keepKey ? '已配置，留空保留原密钥' : '输入密钥'
                " /></label
            ><label v-else-if="field === 'apiFormat'"
              >API 格式<Select
                v-model:value="draft.apiFormat"
                class="w-full"
                :options="
                  ['openai', 'anthropic'].map((value) => ({ value }))
                " /></label
            ><label v-else-if="field === 'model'"
              >模型名称
              <div class="flex gap-2">
                <AutoComplete
                  v-model:value="draft.model"
                  class="min-w-0 flex-1"
                  :options="modelOptions"
                  placeholder="输入或选择模型"
                /><Button
                  v-if="active === 'llm' || active === 'image'"
                  :loading="fetching"
                  :disabled="!draft.apiKey || !draft.baseUrl"
                  @click="fetchModels"
                  >获取列表</Button
                >
              </div></label
            ><label
              v-else-if="
                field === 'baseUrl' ||
                field === 'name' ||
                field === 'websiteUrl'
              "
              >{{ labels[field] }}<Input v-model:value="draft[field]" /></label
          ></template>
          <div v-if="provider">
            <Button :loading="testing" :disabled="saving" @click="testConnection">
              {{ active === 'llm' ? '测试连接' : '测试模型目录' }}
            </Button>
            <p class="mt-2 text-sm text-muted-foreground">
              {{ active === 'llm' ? '策略、执笔和降 AI 共用此模型。测试会发送一次简短请求。' : '仅查询厂商目录和模型名称，不会生成媒体。' }}
            </p>
          </div>
        </section>
      </div>
    </Modal>
  </div>
</template>
<style scoped>
.setting-row {
  display: grid;
  grid-template-columns: 8rem minmax(0, 1fr) auto;
  align-items: center;
  gap: 1rem;
  border-bottom: 1px solid hsl(var(--border));
  padding: 1rem 0;
}
.model-dialog {
  display: grid;
  grid-template-columns: minmax(14rem, 2fr) minmax(0, 3fr);
  gap: 1.5rem;
  padding: 1rem 0;
}
.vendor-list {
  display: grid;
  gap: 0.25rem;
  max-height: min(52vh, 28rem);
  overflow: auto;
  align-content: start;
}
.vendor-list button {
  display: flex;
  align-items: center;
  gap: 0.65rem;
  text-align: left;
  border-radius: 6px;
  padding: 0.55rem 0.65rem;
}
.vendor-list button[aria-pressed='true'] {
  background: hsl(var(--accent));
  font-weight: 600;
}
.vendor-list img {
  width: 1.6rem;
  height: 1.6rem;
  object-fit: contain;
}
@media (max-width: 700px) {
  .setting-row,
  .model-dialog {
    grid-template-columns: minmax(0, 1fr);
  }
  .vendor-list {
    max-height: 10rem;
  }
}
</style>
