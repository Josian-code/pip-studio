<script setup lang="ts">
import type { AccountContentDefaults } from '../api/account-content-defaults.types';
import type { AccountProfileDraft } from '../lib/account-preferences-form';
import { computed, ref, watch, watchEffect } from 'vue';
import {
  AutoComplete,
  Button,
  Descriptions,
  Empty,
  FormItem,
  Input,
  Select,
  TabPane,
  Tabs,
  Tooltip,
} from 'ant-design-vue';
import { CircleHelp } from 'lucide-vue-next';
import { ACCOUNT_PUBLISH_CONTENT_LABELS } from '#/features/publish';
import { getAdminAccountContentDomains } from '../api/platform-account-admin.api';
import {
  ACCOUNT_PROFILE_HELP,
  ACCOUNT_PROFILE_OPTIONS,
  ACCOUNT_PROFILE_LANGUAGE_OPTIONS,
  ACCOUNT_STYLE_FIELDS,
} from '../config/account-preferences.constant';
import { accountContentDefaultSections } from '../lib/account-content-defaults-summary';
import { initializePlatformContentDefaults } from '../lib/platform-content-defaults';
import AccountContentDefaultsEditor from './AccountContentDefaultsEditor.vue';

const props = defineProps<{
  profile: AccountProfileDraft;
  platformDefaults?: AccountContentDefaults | null;
  types: string[];
  editable?: boolean;
  disabled?: boolean;
}>();
const domainOptions = ref<{ label: string; value: string }[]>([]);
const domainError = ref(false);
const domainRevision = ref(0);
watchEffect(async (onCleanup) => {
  if (!props.editable) return;
  void domainRevision.value;
  const controller = new AbortController();
  onCleanup(() => controller.abort());
  domainError.value = false;
  try {
    const values = await getAdminAccountContentDomains(controller.signal);
    if (!controller.signal.aborted) domainOptions.value = values.filter((value) => value.enabled)
      .map(({ label }) => ({ label, value: label }));
  } catch {
    if (!controller.signal.aborted) domainError.value = true;
  }
});
const types = computed(() =>
  (['article', 'image', 'video', 'audio'] as const).filter((type) => props.types.includes(type)),
);
const selectedType = ref<keyof AccountContentDefaults>();
watch(
  types,
  (values) => {
    if (!selectedType.value || !values.includes(selectedType.value)) selectedType.value = values[0];
  },
  { immediate: true },
);
const inherited = computed(() =>
  initializePlatformContentDefaults(types.value, props.platformDefaults),
);
const defaults = computed(() =>
  accountContentDefaultSections(props.profile.contentDefaults, inherited.value),
);
const commonFields = [
  {
    key: 'audience',
    label: '目标受众',
    max: 4000,
  },
  {
    key: 'domain',
    label: '内容领域',
    max: 128,
  },
  {
    key: 'writingPersona',
    label: '表达角色',
    max: 128,
  },
  {
    key: 'writingStyle',
    label: '表达手法',
    max: 8000,
  },
  {
    key: 'visualStyle',
    label: '整体视觉基调',
    max: 4000,
  },
] as const;
const commonLines = computed(() =>
  [
    { label: '账号定位', value: props.profile.positioning },
    ...commonFields.map((field) => ({
      label: field.label,
      value: props.profile[field.key],
    })),
    { label: '关注主题', value: props.profile.topics.join('、') },
    {
      label: '语言',
      value:
        ACCOUNT_PROFILE_LANGUAGE_OPTIONS.find(
          (option) => option.value === props.profile.languageTag,
        )?.label || props.profile.languageTag,
    },
    { label: '语气', value: props.profile.constraints.tone },
    {
      label: '禁用词与表达',
      value: props.profile.constraints.avoidTerms.join('、'),
    },
    {
      label: '必须保留的信息',
      value: props.profile.constraints.mustPreserve.join('、'),
    },
    { label: '补充要求', value: props.profile.constraints.notes },
  ].filter((line) => line.value),
);
function selectOptions(values: readonly string[]) {
  return values.map((value) => ({ label: value, value }));
}
const languageOptions = computed(() => {
  const options = [...ACCOUNT_PROFILE_LANGUAGE_OPTIONS];
  const current = props.profile.languageTag;
  if (current && !options.some((option) => option.value === current))
    options.push({ value: current, label: current });
  return options;
});
function styleValue(type: keyof AccountContentDefaults, key: string): string {
  const module = props.profile.mediaPreferences[ACCOUNT_STYLE_FIELDS[type].module];
  return (module as Record<string, string> | undefined)?.[key] || '';
}
function setStyle(type: keyof AccountContentDefaults, key: string, value: string | undefined) {
  const module = ACCOUNT_STYLE_FIELDS[type].module;
  props.profile.mediaPreferences[module] = {
    ...props.profile.mediaPreferences[module],
    [key]: value || null,
  };
}
function resetDefaults(type: keyof AccountContentDefaults) {
  delete props.profile.contentDefaults[type];
}
</script>

<template>
  <div class="grid min-w-0 gap-6">
    <section>
      <h3 class="mb-4 flex items-center gap-2 text-base font-semibold">
        账号画像
        <Tooltip
          :trigger="['hover', 'focus']"
          title="所有平台共用，用于指导账号创作、推荐适合成品的账号。按长期方向填写，非必填项可留空。"
        >
          <button type="button" aria-label="账号画像说明" class="inline-flex text-muted-foreground">
            <CircleHelp :size="15" />
          </button>
        </Tooltip>
      </h3>
      <div v-if="editable" class="grid items-start gap-x-5 sm:grid-cols-2">
        <FormItem class="sm:col-span-2" :name="['profile', 'positioning']">
          <template #label>
            <span class="inline-flex items-center gap-1"
              >账号定位
              <Tooltip :trigger="['hover', 'focus']" :title="ACCOUNT_PROFILE_HELP.positioning">
                <button
                  type="button"
                  aria-label="账号定位填写说明"
                  class="inline-flex text-muted-foreground"
                  @click.stop.prevent
                >
                  <CircleHelp :size="14" />
                </button>
              </Tooltip>
            </span>
          </template>
          <Input.TextArea
            v-model:value="profile.positioning"
            :maxlength="4000"
            :auto-size="{ minRows: 2, maxRows: 5 }"
            placeholder="这个账号为谁提供什么价值"
            :disabled="disabled"
          />
        </FormItem>
        <FormItem v-for="field in commonFields" :key="field.key" :name="['profile', field.key]">
          <template #label>
            <span class="inline-flex items-center gap-1"
              >{{ field.label }}
              <Tooltip :trigger="['hover', 'focus']" :title="ACCOUNT_PROFILE_HELP[field.key]">
                <button
                  type="button"
                  :aria-label="`${field.label}填写说明`"
                  class="inline-flex text-muted-foreground"
                  @click.stop.prevent
                >
                  <CircleHelp :size="14" />
                </button>
              </Tooltip>
            </span>
          </template>
          <AutoComplete
            v-model:value="profile[field.key]"
            :options="field.key === 'domain' ? domainOptions : selectOptions(ACCOUNT_PROFILE_OPTIONS[field.key])"
            :default-active-first-option="false"
            allow-clear
            show-arrow
            :placeholder="field.key === 'domain' ? '选择大类，如教育、美食、科技，也可自定义' : '选择常用项，或直接输入'"
            :disabled="disabled"
            ><Input :maxlength="field.max"
          /></AutoComplete>
          <div v-if="field.key === 'domain' && domainError" role="status" class="mt-2 text-xs text-muted-foreground">
            领域选项读取失败，可直接输入。<Button type="link" size="small" @click="domainRevision++">重试</Button>
          </div>
        </FormItem>
        <FormItem :name="['profile', 'topics']">
          <template #label>
            <span class="inline-flex items-center gap-1"
              >关注主题（选填）
              <Tooltip :trigger="['hover', 'focus']" :title="ACCOUNT_PROFILE_HELP.topics">
                <button
                  type="button"
                  aria-label="关注主题填写说明"
                  class="inline-flex text-muted-foreground"
                  @click.stop.prevent
                >
                  <CircleHelp :size="14" />
                </button>
              </Tooltip>
            </span>
          </template>
          <Select
            v-model:value="profile.topics"
            mode="tags"
            :options="selectOptions(ACCOUNT_PROFILE_OPTIONS.topics)"
            :token-separators="['、', ',']"
            :disabled="disabled"
            placeholder="填写具体主题，如幼小衔接、家庭阅读，回车确认"
        /></FormItem>
        <FormItem :name="['profile', 'languageTag']">
          <template #label>
            <span class="inline-flex items-center gap-1"
              >语言
              <Tooltip :trigger="['hover', 'focus']" :title="ACCOUNT_PROFILE_HELP.languageTag">
                <button
                  type="button"
                  aria-label="语言填写说明"
                  class="inline-flex text-muted-foreground"
                  @click.stop.prevent
                >
                  <CircleHelp :size="14" />
                </button>
              </Tooltip>
            </span>
          </template>
          <Select
            v-model:value="profile.languageTag"
            :options="languageOptions"
            :disabled="disabled"
        /></FormItem>
        <FormItem :name="['profile', 'constraints', 'tone']">
          <template #label>
            <span class="inline-flex items-center gap-1"
              >语气
              <Tooltip :trigger="['hover', 'focus']" :title="ACCOUNT_PROFILE_HELP.tone">
                <button
                  type="button"
                  aria-label="语气填写说明"
                  class="inline-flex text-muted-foreground"
                  @click.stop.prevent
                >
                  <CircleHelp :size="14" />
                </button>
              </Tooltip>
            </span>
          </template>
          <AutoComplete
            v-model:value="profile.constraints.tone"
            :options="selectOptions(ACCOUNT_PROFILE_OPTIONS.tone)"
            :default-active-first-option="false"
            allow-clear
            show-arrow
            :disabled="disabled"
            placeholder="选择语气，或直接输入"
            ><Input :maxlength="1000" /></AutoComplete
        ></FormItem>
        <FormItem :name="['profile', 'constraints', 'avoidTerms']">
          <template #label>
            <span class="inline-flex items-center gap-1"
              >禁用词与表达
              <Tooltip :trigger="['hover', 'focus']" :title="ACCOUNT_PROFILE_HELP.avoidTerms">
                <button
                  type="button"
                  aria-label="禁用词与表达填写说明"
                  class="inline-flex text-muted-foreground"
                  @click.stop.prevent
                >
                  <CircleHelp :size="14" />
                </button>
              </Tooltip>
            </span>
          </template>
          <Select
            v-model:value="profile.constraints.avoidTerms"
            mode="tags"
            :max-tag-count="4"
            :disabled="disabled"
            placeholder="输入具体词句后回车，如：全网第一"
        /></FormItem>
        <FormItem :name="['profile', 'constraints', 'mustPreserve']">
          <template #label>
            <span class="inline-flex items-center gap-1"
              >必须保留的信息
              <Tooltip :trigger="['hover', 'focus']" :title="ACCOUNT_PROFILE_HELP.mustPreserve">
                <button
                  type="button"
                  aria-label="必须保留的信息填写说明"
                  class="inline-flex text-muted-foreground"
                  @click.stop.prevent
                >
                  <CircleHelp :size="14" />
                </button>
              </Tooltip>
            </span>
          </template>
          <Select
            v-model:value="profile.constraints.mustPreserve"
            mode="tags"
            :max-tag-count="4"
            :disabled="disabled"
            placeholder="输入固定品牌名称或声明后回车，非必填"
        /></FormItem>
        <FormItem class="sm:col-span-2" :name="['profile', 'constraints', 'notes']">
          <template #label>
            <span class="inline-flex items-center gap-1"
              >补充要求
              <Tooltip :trigger="['hover', 'focus']" :title="ACCOUNT_PROFILE_HELP.notes">
                <button
                  type="button"
                  aria-label="补充要求填写说明"
                  class="inline-flex text-muted-foreground"
                  @click.stop.prevent
                >
                  <CircleHelp :size="14" />
                </button>
              </Tooltip>
            </span>
          </template>
          <Input.TextArea
            v-model:value="profile.constraints.notes"
            :maxlength="8000"
            :auto-size="{ minRows: 2, maxRows: 5 }"
            placeholder="如：不夸大效果、关键事实注明来源"
            :disabled="disabled"
        /></FormItem>
      </div>
      <Descriptions v-else-if="commonLines.length" :column="{ xs: 1, md: 2 }">
        <Descriptions.Item v-for="line in commonLines" :key="line.label" :label="line.label"
          ><span class="whitespace-pre-wrap break-words">{{ line.value }}</span></Descriptions.Item
        >
      </Descriptions>
      <Empty
        v-else
        :image="Empty.PRESENTED_IMAGE_SIMPLE"
        description="尚未设置画像，可编辑账号定位、目标受众与表达风格"
      />
    </section>
    <section class="border-t border-border pt-5">
      <div class="mb-3 flex flex-wrap items-center gap-2">
        <h3 class="m-0 text-base font-semibold">创作偏好</h3>
        <Tooltip
          :trigger="['hover', 'focus']"
          title="只显示平台支持的形式。参数逐项采用账号自定义值，否则使用平台默认；平台未配置时使用系统基础值。本次创作仍可调整。配图数量用于规划，不会自动生成配图；视频和音频偏好在对应生产能力接入后使用。"
        >
          <button type="button" aria-label="创作偏好说明" class="inline-flex text-muted-foreground">
            <CircleHelp :size="15" />
          </button>
        </Tooltip>
      </div>
      <Tabs v-if="types.length" v-model:active-key="selectedType" class="min-w-0">
        <TabPane v-for="type in types" :key="type" :tab="ACCOUNT_PUBLISH_CONTENT_LABELS[type]">
          <div class="mb-4 flex items-center justify-between gap-3">
            <span class="text-sm text-muted-foreground">{{
              editable ? '调整此账号的生成规格，清空可恢复默认' : '当前生效的生成规格'
            }}</span>
            <Button
              v-if="editable && profile.contentDefaults[type]"
              type="link"
              size="small"
              :disabled="disabled"
              @click="resetDefaults(type)"
              >全部恢复默认</Button
            >
          </div>
          <AccountContentDefaultsEditor
            v-if="editable"
            :type="type"
            :value="profile.contentDefaults"
            :inherited="inherited"
            :disabled="disabled"
            @update:value="profile.contentDefaults = $event"
          />
          <div v-else class="grid gap-3 sm:grid-cols-2 xl:grid-cols-3">
            <div
              v-for="line in defaults.find((section) => section.type === type)?.lines"
              :key="line.label"
              class="rounded-md border border-border px-4 py-3"
            >
              <div class="mb-2 flex items-center justify-between gap-2 text-sm">
                <span class="text-muted-foreground">{{ line.label }}</span
                ><span class="text-xs text-muted-foreground">{{
                  line.source === '账号自定义' ? '账号自定义' : '默认'
                }}</span>
              </div>
              <span class="font-medium">{{ line.value }}</span>
            </div>
          </div>
          <div v-if="editable" class="mt-5 grid items-start gap-x-5 sm:grid-cols-2">
            <FormItem
              v-for="field in ACCOUNT_STYLE_FIELDS[type].fields"
              :key="field.key"
              :label="field.label"
              :html-for="`account-style-${type}-${field.key}`"
            >
              <AutoComplete
                :id="`account-style-${type}-${field.key}`"
                :value="styleValue(type, field.key)"
                :options="selectOptions(field.options)"
                :default-active-first-option="false"
                allow-clear
                show-arrow
                :disabled="disabled"
                placeholder="选择表达偏好，或直接输入"
                @update:value="setStyle(type, field.key, $event as string | undefined)"
                ><Input :maxlength="1000"
              /></AutoComplete>
            </FormItem>
          </div>
          <Descriptions v-else class="mt-5" :column="{ xs: 1, md: 2 }">
            <template v-for="field in ACCOUNT_STYLE_FIELDS[type].fields" :key="field.key">
              <Descriptions.Item v-if="styleValue(type, field.key)" :label="field.label"
                ><span class="whitespace-pre-wrap break-words">{{
                  styleValue(type, field.key)
                }}</span></Descriptions.Item
              >
            </template>
          </Descriptions>
        </TabPane>
      </Tabs>
      <Empty
        v-else
        :image="Empty.PRESENTED_IMAGE_SIMPLE"
        description="平台尚未配置支持的内容形式"
      />
    </section>
  </div>
</template>

<style scoped>
/* 清除与展开各占一个位置，文字同时避让两个图标。 */
:deep(.ant-select-auto-complete .ant-select-clear) {
  inset-inline-end: 2rem;
}

:deep(.ant-select-auto-complete .ant-input) {
  padding-inline-end: 3.5rem;
}
</style>
