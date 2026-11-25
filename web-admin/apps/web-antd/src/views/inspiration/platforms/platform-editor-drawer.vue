<script setup lang="ts">
import type {
  AdminPlatform,
  AdminPlatformCreatePayload,
  AdminPlatformUpdatePayload,
} from '#/features/inspiration/api';

import type { FormInstance } from 'ant-design-vue';
import type { Rule } from 'ant-design-vue/es/form';

import { computed, nextTick, reactive, ref, watch } from 'vue';

import { uploadAdminPlatformLogo } from '#/features/inspiration/api';
import {
  platformAccessRegionOptions,
  platformTypeOptions,
} from '#/features/inspiration/model';
import { getPipAssetUrl } from '#/lib/pip-entry';
import {
  Alert,
  Avatar,
  Button,
  Col,
  Drawer,
  Form,
  FormItem,
  Input,
  InputNumber,
  Row,
  Select,
  Space,
  Switch,
  Tooltip,
} from 'ant-design-vue';
import { CircleHelp, Upload } from 'lucide-vue-next';

interface PlatformFormState {
  accessRegion: string;
  aliasesText: string;
  catalogVisible: boolean;
  heatWeight: number;
  homeUrl: string;
  logoSourceUrl: string;
  platformKey: string;
  platformName: string;
  platformType: string;
  nsfw: boolean;
  sortWeight: number;
}

const props = withDefaults(
  defineProps<{
    error?: string;
    loading?: boolean;
    open: boolean;
    platform?: AdminPlatform | null;
  }>(),
  {
    error: '',
    loading: false,
    platform: null,
  },
);

const emit = defineEmits<{
  submit: [payload: AdminPlatformCreatePayload | AdminPlatformUpdatePayload];
  'update:open': [value: boolean];
}>();

const formRef = ref<FormInstance>();
const form = reactive<PlatformFormState>({
  accessRegion: 'domestic',
  aliasesText: '',
  catalogVisible: true,
  heatWeight: 1,
  homeUrl: '',
  logoSourceUrl: '',
  platformKey: '',
  platformName: '',
  platformType: 'other',
  nsfw: false,
  sortWeight: 0,
});

const logoInput = ref<HTMLInputElement>();
const logoUploading = ref(false);
const logoError = ref('');

const editing = computed(() => Boolean(props.platform));
const title = computed(() =>
  editing.value
    ? `编辑平台 · ${props.platform?.platformName || ''}`
    : '新增平台',
);

const rules: Record<string, Rule[]> = {
  homeUrl: [{ message: '请输入有效的网址', type: 'url' }],
  platformKey: [{ message: '请输入平台标识', required: true }],
  platformName: [{ message: '请输入平台名称', required: true }],
};

function resetForm() {
  const platform = props.platform;
  form.aliasesText = (platform?.aliases || []).join(', ');
  form.catalogVisible = platform?.catalogVisible ?? true;
  form.heatWeight = Number(platform?.heatWeight ?? 1);
  form.homeUrl = platform?.homeUrl || '';
  form.accessRegion = platform?.accessRegion || 'domestic';
  form.logoSourceUrl = '';
  form.platformKey = platform?.platformKey || '';
  form.platformName = platform?.platformName || '';
  form.platformType = platform?.platformType || 'other';
  form.nsfw = Boolean(platform?.nsfw);
  form.sortWeight = Number(platform?.sortWeight ?? 0);
  void nextTick(() => formRef.value?.clearValidate());
}

const logoPreviewUrl = computed(() =>
  getPipAssetUrl(
    form.logoSourceUrl || props.platform?.logoUrl,
    import.meta.env.BASE_URL,
  ),
);

function chooseLogo() {
  logoInput.value?.click();
}

async function handleLogoChange(event: Event) {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0];
  input.value = '';
  if (!file) return;
  if (!file.type.startsWith('image/')) {
    logoError.value = '请选择图片文件';
    return;
  }
  if (file.size > 2 * 1024 * 1024) {
    logoError.value = 'Logo 文件不能超过 2MB';
    return;
  }
  logoError.value = '';
  logoUploading.value = true;
  try {
    const asset = await uploadAdminPlatformLogo(file);
    if (!asset.publicUrl) throw new Error('Logo 上传后未返回地址');
    form.logoSourceUrl = asset.publicUrl;
  } catch (error) {
    logoError.value = error instanceof Error ? error.message : 'Logo 上传失败';
  } finally {
    logoUploading.value = false;
  }
}

watch(
  () => [props.open, props.platform?.platformId, props.platform?.version],
  resetForm,
  { immediate: true },
);

function parseAliases() {
  return form.aliasesText
    .split(',')
    .map((item) => item.trim())
    .filter(Boolean);
}

function createPayload(): AdminPlatformCreatePayload {
  return {
    accessRegion: form.accessRegion,
    aliases: parseAliases(),
    catalogVisible: form.catalogVisible,
    heatWeight: Number(form.heatWeight),
    homeUrl: form.homeUrl.trim(),
    logoSourceUrl: form.logoSourceUrl.trim(),
    platformKey: form.platformKey.trim(),
    platformName: form.platformName.trim(),
    platformType: form.platformType,
    nsfw: form.nsfw,
    sortWeight: Number(form.sortWeight),
  };
}

function buildPayload() {
  const created = createPayload();
  if (!props.platform) {
    return created;
  }

  const { logoSourceUrl, ...common } = created;
  return {
    ...common,
    catalogVisible: form.catalogVisible,
    version: Number(props.platform.version || 0),
    ...(logoSourceUrl ? { logoSourceUrl } : {}),
  } satisfies AdminPlatformUpdatePayload;
}

async function submit() {
  try {
    await formRef.value?.validate();
  } catch {
    return;
  }
  emit('submit', buildPayload());
}

function close() {
  if (!props.loading) {
    emit('update:open', false);
  }
}
</script>

<template>
  <Drawer
    destroy-on-close
    :open="open"
    :title="title"
    width="min(680px, 100vw)"
    @close="close"
  >
    <template #extra>
      <Space>
        <Button :disabled="loading" @click="close">取消</Button>
        <Button type="primary" :loading="loading" @click="submit">
          保存
        </Button>
      </Space>
    </template>

    <Space direction="vertical" :size="20" class="w-full">
      <Alert v-if="error" show-icon type="error" :message="error" />
      <Form
        ref="formRef"
        :model="form"
        :rules="rules"
        layout="vertical"
        @finish="submit"
      >
        <Row :gutter="16">
          <Col :span="24">
            <div class="mb-4 text-base font-semibold">平台资料</div>
          </Col>
          <Col :span="24">
            <FormItem label="Logo">
              <button
                aria-label="更换平台 Logo"
                class="group cursor-pointer rounded-md border-0 bg-transparent p-0 disabled:cursor-not-allowed disabled:opacity-60"
                type="button"
                :disabled="logoUploading"
                @click="chooseLogo"
              >
                <span class="relative block size-16 overflow-hidden rounded-md">
                  <Avatar
                    shape="square"
                    :size="64"
                    :src="logoPreviewUrl || undefined"
                  >
                    {{ form.platformName.slice(0, 1) || 'P' }}
                  </Avatar>
                  <span
                    class="pointer-events-none absolute inset-0 grid place-items-center bg-black/45 text-white opacity-0 transition-opacity group-hover:opacity-100"
                  >
                    <Upload class="size-5" />
                  </span>
                </span>
              </button>
              <span v-if="logoError" class="text-xs text-red-500">{{
                logoError
              }}</span>
              <input
                ref="logoInput"
                accept="image/png,image/jpeg,image/webp"
                aria-hidden="true"
                style="display: none"
                type="file"
                @change="handleLogoChange"
              />
            </FormItem>
          </Col>
          <Col :xs="24" :sm="12">
            <FormItem label="平台名称" name="platformName">
              <Input
                v-model:value="form.platformName"
                placeholder="用户看到的平台名称"
              />
            </FormItem>
          </Col>
          <Col :xs="24" :sm="12">
            <FormItem name="platformKey">
              <template #label>
                平台标识
                <Tooltip title="系统唯一标识，创建后不可修改">
                  <CircleHelp
                    class="ml-1 inline-block size-3.5 text-muted-foreground"
                  />
                </Tooltip>
              </template>
              <Input
                v-model:value="form.platformKey"
                :disabled="editing"
                placeholder="例如 bilibili"
              />
            </FormItem>
          </Col>
          <Col :xs="24" :sm="12">
            <FormItem label="平台类型" name="platformType">
              <Select
                v-model:value="form.platformType"
                :options="platformTypeOptions"
              />
            </FormItem>
          </Col>
          <Col :xs="24" :sm="12">
            <FormItem label="平台官网" name="homeUrl">
              <Input v-model:value="form.homeUrl" placeholder="https://..." />
            </FormItem>
          </Col>
          <Col :xs="24" :sm="12">
            <FormItem>
              <template #label>
                搜索别名
                <Tooltip title="用于后台搜索平台，不改变前台展示名称">
                  <CircleHelp
                    class="ml-1 inline-block size-3.5 text-muted-foreground"
                  />
                </Tooltip>
              </template>
              <Input
                v-model:value="form.aliasesText"
                placeholder="例如 B站, 哔哩哔哩"
              />
            </FormItem>
          </Col>
          <Col :xs="24" :sm="12">
            <FormItem name="accessRegion">
              <template #label>
                平台归属
                <Tooltip title="区分国内平台和国外平台，用于访问策略标记">
                  <CircleHelp
                    class="ml-1 inline-block size-3.5 text-muted-foreground"
                  />
                </Tooltip>
              </template>
              <Select
                v-model:value="form.accessRegion"
                :options="platformAccessRegionOptions"
              />
            </FormItem>
          </Col>
          <Col :xs="24" :sm="12">
            <FormItem>
              <template #label>
                NSFW 平台
                <Tooltip title="标记成人或敏感内容平台；中国大陆环境不开放">
                  <CircleHelp
                    class="ml-1 inline-block size-3.5 text-muted-foreground"
                  />
                </Tooltip>
              </template>
              <div class="flex min-h-8 items-center">
                <Switch v-model:checked="form.nsfw" />
              </div>
            </FormItem>
          </Col>
          <Col :span="24">
            <div class="mb-4 mt-2 text-base font-semibold">治理与排序</div>
          </Col>
          <Col :xs="24" :sm="12">
            <FormItem>
              <template #label>
                <span class="inline-flex items-center gap-1 whitespace-nowrap">
                  前台显示
                  <Tooltip
                    title="关闭后用户无法在前台平台列表中看到该平台，但不影响后台管理和渠道采集"
                  >
                    <CircleHelp class="size-3.5 text-muted-foreground" />
                  </Tooltip>
                </span>
              </template>
              <div class="flex min-h-8 items-center">
                <Switch v-model:checked="form.catalogVisible" />
              </div>
            </FormItem>
          </Col>
          <Col :xs="24" :sm="12">
            <FormItem>
              <template #label>
                平台热度权重
                <Tooltip
                  title="权重越大，平台热点热度越高；0 表示不贡献全网热度。"
                >
                  <CircleHelp
                    class="ml-1 inline-block size-3.5 text-muted-foreground"
                  />
                </Tooltip>
              </template>
              <InputNumber
                v-model:value="form.heatWeight"
                class="w-full"
                :max="1"
                :min="0"
                :precision="4"
                :step="0.1"
              />
            </FormItem>
          </Col>
          <Col :xs="24" :sm="12">
            <FormItem>
              <template #label>
                目录排序值
                <Tooltip title="数值越小，在平台目录中越靠前">
                  <CircleHelp
                    class="ml-1 inline-block size-3.5 text-muted-foreground"
                  />
                </Tooltip>
              </template>
              <InputNumber
                v-model:value="form.sortWeight"
                class="w-full"
                :min="-999999"
                :precision="0"
                :step="1"
              />
            </FormItem>
          </Col>
        </Row>
      </Form>
    </Space>
  </Drawer>
</template>
