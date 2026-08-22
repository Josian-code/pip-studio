<script setup lang="ts">
import type {
  AdminPlatform,
  AdminPlatformCreatePayload,
  AdminPlatformUpdatePayload,
} from '#/features/inspiration/api';

import type { FormInstance } from 'ant-design-vue';
import type { Rule } from 'ant-design-vue/es/form';

import { computed, nextTick, reactive, ref, watch } from 'vue';

import {
  platformLifecycleOptions,
  platformTypeOptions,
  regionOptions,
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
  Textarea,
} from 'ant-design-vue';

interface PlatformFormState {
  aliasesText: string;
  catalogVisible: boolean;
  defaultLanguage: string;
  defaultRegion: string;
  defaultTimezone: string;
  heatWeight: number;
  homeUrl: string;
  lifecycleStatus: string;
  logoSourceUrl: string;
  platformKey: string;
  platformName: string;
  platformType: string;
  reason: string;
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
  aliasesText: '',
  catalogVisible: false,
  defaultLanguage: 'zh-CN',
  defaultRegion: 'global',
  defaultTimezone: 'Asia/Shanghai',
  heatWeight: 1,
  homeUrl: '',
  lifecycleStatus: 'active',
  logoSourceUrl: '',
  platformKey: '',
  platformName: '',
  platformType: 'other',
  reason: '',
  sortWeight: 0,
});

const editing = computed(() => Boolean(props.platform));
const title = computed(() =>
  editing.value
    ? `编辑平台 · ${props.platform?.platformName || ''}`
    : '新增平台',
);

const rules: Record<string, Rule[]> = {
  defaultLanguage: [{ message: '请输入默认语言', required: true }],
  defaultTimezone: [{ message: '请输入默认时区', required: true }],
  homeUrl: [{ message: '请输入有效的网址', type: 'url' }],
  platformKey: [{ message: '请输入平台标识', required: true }],
  platformName: [{ message: '请输入平台名称', required: true }],
};

function resetForm() {
  const platform = props.platform;
  form.aliasesText = (platform?.aliases || []).join(', ');
  form.catalogVisible = Boolean(platform?.catalogVisible);
  form.heatWeight = Number(platform?.heatWeight ?? 1);
  form.homeUrl = platform?.homeUrl || '';
  form.defaultLanguage = platform?.defaultLanguage || 'zh-CN';
  form.lifecycleStatus = platform?.lifecycleStatus || 'active';
  form.logoSourceUrl = '';
  form.platformKey = platform?.platformKey || '';
  form.platformName = platform?.platformName || '';
  form.platformType = platform?.platformType || 'other';
  form.reason = '';
  form.defaultRegion = platform?.defaultRegion || 'global';
  form.sortWeight = Number(platform?.sortWeight ?? 0);
  form.defaultTimezone = platform?.defaultTimezone || 'Asia/Shanghai';
  void nextTick(() => formRef.value?.clearValidate());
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
    aliases: parseAliases(),
    defaultLanguage: form.defaultLanguage.trim(),
    defaultRegion: form.defaultRegion,
    defaultTimezone: form.defaultTimezone.trim(),
    heatWeight: Number(form.heatWeight),
    homeUrl: form.homeUrl.trim(),
    lifecycleStatus: form.lifecycleStatus,
    logoSourceUrl: form.logoSourceUrl.trim(),
    platformKey: form.platformKey.trim(),
    platformName: form.platformName.trim(),
    platformType: form.platformType,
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
    reason: form.reason.trim(),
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

function platformLogoUrl(value: null | string | undefined) {
  return getPipAssetUrl(value, import.meta.env.BASE_URL);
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
          {{ editing ? '预览变更影响' : '创建平台' }}
        </Button>
      </Space>
    </template>

    <Space direction="vertical" :size="20" class="w-full">
      <Alert v-if="error" show-icon type="error" :message="error" />
      <Alert
        show-icon
        type="info"
        message="平台是主数据和用户入口"
        description="热榜、订阅与运行能力由所属渠道聚合，这里只维护平台资料、目录入口和平台生命周期。"
      />

      <Form
        ref="formRef"
        :model="form"
        :rules="rules"
        layout="vertical"
        @finish="submit"
      >
        <Row :gutter="16">
          <Col :span="24">
            <div class="mb-4 text-base font-semibold">基础资料</div>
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
            <FormItem label="平台标识" name="platformKey">
              <Input
                v-model:value="form.platformKey"
                :disabled="editing"
                placeholder="例如 bilibili"
              />
              <div class="mt-1 text-xs text-muted-foreground">
                系统唯一标识，创建后不可修改
              </div>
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
            <FormItem label="别名">
              <Input
                v-model:value="form.aliasesText"
                placeholder="多个别名用英文逗号分隔"
              />
            </FormItem>
          </Col>
          <Col :span="24">
            <FormItem label="平台 Logo">
              <div class="flex items-center gap-3">
                <Avatar
                  shape="square"
                  :size="44"
                  :src="platformLogoUrl(platform?.logoUrl) || undefined"
                >
                  {{ form.platformName.slice(0, 1) || 'P' }}
                </Avatar>
                <Input
                  v-model:value="form.logoSourceUrl"
                  :placeholder="
                    editing
                      ? '留空保持现有 Logo'
                      : '填写本地受管资源路径或 HTTPS 地址'
                  "
                />
              </div>
            </FormItem>
          </Col>

          <Col :span="24">
            <div class="mb-4 mt-2 text-base font-semibold">默认设置</div>
          </Col>
          <Col :xs="24" :sm="12">
            <FormItem label="默认区域" name="defaultRegion">
              <Select
                v-model:value="form.defaultRegion"
                :options="regionOptions"
              />
            </FormItem>
          </Col>
          <Col :xs="24" :sm="12">
            <FormItem label="默认语言" name="defaultLanguage">
              <Input
                v-model:value="form.defaultLanguage"
                placeholder="例如 zh-CN"
              />
            </FormItem>
          </Col>
          <Col :xs="24" :sm="12">
            <FormItem label="默认时区" name="defaultTimezone">
              <Input
                v-model:value="form.defaultTimezone"
                placeholder="例如 Asia/Shanghai"
              />
            </FormItem>
          </Col>

          <Col :span="24">
            <div class="mb-4 mt-2 text-base font-semibold">治理与排序</div>
          </Col>
          <Col :xs="24" :sm="12">
            <FormItem label="平台生命周期" name="lifecycleStatus">
              <Select
                v-model:value="form.lifecycleStatus"
                :options="platformLifecycleOptions"
              />
            </FormItem>
          </Col>
          <Col v-if="editing" :xs="24" :sm="12">
            <FormItem label="前台目录入口">
              <div class="flex min-h-8 items-center justify-between gap-4">
                <span class="text-sm text-muted-foreground">
                  只控制平台入口，不停止渠道采集
                </span>
                <Switch v-model:checked="form.catalogVisible" />
              </div>
            </FormItem>
          </Col>
          <Col :xs="24" :sm="12">
            <FormItem label="平台热度权重">
              <InputNumber
                v-model:value="form.heatWeight"
                class="w-full"
                :max="10"
                :min="0.1"
                :precision="4"
                :step="0.1"
              />
            </FormItem>
          </Col>
          <Col :xs="24" :sm="12">
            <FormItem label="目录排序值">
              <InputNumber
                v-model:value="form.sortWeight"
                class="w-full"
                :min="-999999"
                :precision="0"
                :step="1"
              />
              <div class="mt-1 text-xs text-muted-foreground">
                数值越小，在平台目录中越靠前
              </div>
            </FormItem>
          </Col>
          <Col v-if="editing" :span="24">
            <FormItem label="变更原因（高风险变更必填）">
              <Textarea
                v-model:value="form.reason"
                :maxlength="500"
                :rows="4"
                show-count
                placeholder="说明本次变更原因和预期影响"
              />
            </FormItem>
          </Col>
        </Row>
      </Form>
    </Space>
  </Drawer>
</template>
