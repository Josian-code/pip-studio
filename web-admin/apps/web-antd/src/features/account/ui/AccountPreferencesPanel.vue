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
  Switch,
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
import { ARTICLE_WRITING_OPTIONS, articleWritingValue, isLegacyLengthPreset } from '../lib/article-writing';
import { composeNotesWithTailConfig, parseTailConfigFromNotes } from '../lib/account-tail';
import AccountContentDefaultsEditor from './AccountContentDefaultsEditor.vue';

const props = defineProps<{
  profile: AccountProfileDraft;
  platformKey?: string;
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
    label: '写给谁看',
    max: 4000,
  },
  {
    key: 'domain',
    label: '内容领域',
    max: 128,
  },
  {
    key: 'writingPersona',
    label: '叙述视角',
    max: 128,
  },
  {
    key: 'writingStyle',
    label: '文章写法',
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
    { label: '常写主题', value: props.profile.topics.join('、') },
    {
      label: '语言',
      value:
        ACCOUNT_PROFILE_LANGUAGE_OPTIONS.find(
          (option) => option.value === props.profile.languageTag,
        )?.label || props.profile.languageTag,
    },
    { label: '表达语气', value: props.profile.constraints.tone },
    {
      label: '不要出现',
      value: props.profile.constraints.avoidTerms.join('、'),
    },
    {
      label: '必须包含',
      value: props.profile.constraints.mustPreserve.join('、'),
    },
    { label: '其他写作要求', value: tail.value.cleanedNotes },
    { label: '公众号文章 · 关注提醒', value: props.platformKey === 'wechat_mp' && props.types.includes('article') ? tail.value.config.followEnabled ? '开启' : '关闭' : '' },
    { label: '关注文案', value: props.platformKey === 'wechat_mp' && props.types.includes('article') && tail.value.config.followEnabled ? tail.value.config.followText : '' },
    { label: '风险文案', value: tail.value.config.riskText },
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
  if (type === 'image' && key === 'style') props.profile.visualStyle = '';
  props.profile.mediaPreferences[module] = {
    ...props.profile.mediaPreferences[module],
    [key]: value || null,
  };
}
function resetDefaults(type: keyof AccountContentDefaults) {
  delete props.profile.contentDefaults[type];
}
const tail = computed(() => parseTailConfigFromNotes(props.profile.constraints.notes));
const writing = computed(() => articleWritingValue(props.profile.writingStyle, props.profile.mediaPreferences.text?.structure));
const customWriting = ref(false);
const writingChoice = computed(() => customWriting.value || writing.value && !ARTICLE_WRITING_OPTIONS.includes(writing.value) ? 'custom' : writing.value);
const writingOptions = [{ value: '', label: '自动安排' }, ...selectOptions(ARTICLE_WRITING_OPTIONS), { value: 'custom', label: '自定义写法或大纲' }];
function changeWriting(value: string) {
  props.profile.writingStyle = value;
  props.profile.mediaPreferences.text = { ...props.profile.mediaPreferences.text, structure: null,
    ...(isLegacyLengthPreset(props.profile.mediaPreferences.text?.lengthPreference) ? { lengthPreference: null } : {}) };
}
function chooseWriting(value: unknown) {
  customWriting.value = value === 'custom';
  if (!customWriting.value) changeWriting(String(value ?? ''));
}
function changeTail(patch: Partial<typeof tail.value.config>) {
  props.profile.constraints.notes = composeNotesWithTailConfig(tail.value.cleanedNotes, { ...tail.value.config, ...patch });
}
function changeBody(value: string) {
  props.profile.constraints.notes = composeNotesWithTailConfig(value, tail.value.config);
}
function styleFields(type: keyof AccountContentDefaults) {
  return ACCOUNT_STYLE_FIELDS[type].fields.filter((field) => type !== 'article'
    || field.key === 'referenceStyle' || field.key === 'lengthPreference' && styleValue(type, field.key));
}
</script>

<template>
  <div class="grid min-w-0 gap-6">
    <section>
      <h3 class="mb-4 text-base font-semibold">账号画像</h3>
      <div v-if="editable" class="grid items-start gap-x-5 sm:grid-cols-2">
        <FormItem label="目标读者" :name="['profile', 'audience']"><AutoComplete v-model:value="profile.audience" :options="selectOptions(ACCOUNT_PROFILE_OPTIONS.audience)" :disabled="disabled" allow-clear><Input :maxlength="4000" /></AutoComplete></FormItem>
        <FormItem label="表达语气" :name="['profile', 'constraints', 'tone']"><AutoComplete v-model:value="profile.constraints.tone" :options="selectOptions(ACCOUNT_PROFILE_OPTIONS.tone)" :disabled="disabled" allow-clear><Input :maxlength="1000" /></AutoComplete></FormItem>
        <FormItem label="内容领域" :name="['profile', 'domain']"><AutoComplete v-model:value="profile.domain" :options="domainOptions" :disabled="disabled" allow-clear placeholder="选择大类，也可自定义"><Input :maxlength="128" /></AutoComplete>
          <div v-if="domainError" role="status" class="mt-2 text-xs text-muted-foreground">领域选项读取失败，可直接输入。<Button type="link" size="small" @click="domainRevision++">重试</Button></div>
        </FormItem>
        <FormItem label="常写主题" :name="['profile', 'topics']"><Select v-model:value="profile.topics" mode="tags" :options="selectOptions(ACCOUNT_PROFILE_OPTIONS.topics)" :token-separators="['、', ',']" :disabled="disabled" placeholder="细分主题，回车确认" /></FormItem>
        <FormItem class="sm:col-span-2" :name="['profile', 'positioning']"><template #label><span class="inline-flex items-center gap-1">账号定位<Tooltip :trigger="['hover', 'focus']" :title="ACCOUNT_PROFILE_HELP.positioning"><button type="button" aria-label="账号定位填写说明" class="inline-flex text-muted-foreground" @click.stop.prevent><CircleHelp :size="14" /></button></Tooltip></span></template><Input.TextArea v-model:value="profile.positioning" :maxlength="4000" :auto-size="{ minRows: 2, maxRows: 5 }" :disabled="disabled" placeholder="账号长期提供什么价值" /></FormItem>
      </div>
      <Descriptions v-else-if="commonLines.length" :column="{ xs: 1, md: 2 }"><Descriptions.Item v-for="line in commonLines" :key="line.label" :label="line.label"><span class="whitespace-pre-wrap break-words">{{ line.value }}</span></Descriptions.Item></Descriptions>
      <Empty v-else :image="Empty.PRESENTED_IMAGE_SIMPLE" description="尚未设置画像" />
    </section>
    <section class="border-t border-border pt-5">
      <h3 class="mb-4 flex items-center gap-2 text-base font-semibold">创作默认<Tooltip :trigger="['hover', 'focus']" title="长期偏好用于预填本次创作；规格逐项继承平台默认，本次仍可调整。"><button type="button" aria-label="创作默认说明" class="inline-flex text-muted-foreground"><CircleHelp :size="15" /></button></Tooltip></h3>
      <Tabs v-if="types.length" v-model:active-key="selectedType" class="min-w-0">
        <TabPane v-for="type in types" :key="type" :tab="ACCOUNT_PUBLISH_CONTENT_LABELS[type]">
          <div v-if="editable && profile.contentDefaults[type]" class="mb-3 flex justify-end"><Button type="link" size="small" :disabled="disabled" @click="resetDefaults(type)">恢复默认规格</Button></div>
          <AccountContentDefaultsEditor v-if="editable" :type="type" :value="profile.contentDefaults" :inherited="inherited" :disabled="disabled" @update:value="profile.contentDefaults = $event" />
          <div v-else class="grid gap-3 sm:grid-cols-2 xl:grid-cols-3"><div v-for="line in defaults.find((section) => section.type === type)?.lines" :key="line.label" class="rounded-md border border-border px-4 py-3"><div class="mb-2 text-sm text-muted-foreground">{{ line.label }} · {{ line.source }}</div><span class="font-medium">{{ line.value }}</span></div></div>
          <section v-if="editable" class="mt-5">
            <h4 class="mb-4 text-base font-medium">表达设置</h4>
            <div class="grid items-start gap-x-5 sm:grid-cols-2">
              <FormItem v-if="type === 'article'" label="文章写法" class="sm:col-span-2"><Select :value="writingChoice" :options="writingOptions" :disabled="disabled" aria-label="文章写法" @update:value="chooseWriting" /><Input.TextArea v-if="writingChoice === 'custom'" class="mt-3" :value="writing" :maxlength="8000" :auto-size="{minRows: 3, maxRows: 8}" :disabled="disabled" aria-label="自定义写法或大纲" placeholder="填写组织方式或已有大纲" @update:value="changeWriting" /></FormItem>
              <FormItem v-for="field in styleFields(type)" :key="field.key" :label="field.label"><AutoComplete :value="type === 'image' && field.key === 'style' ? styleValue(type, field.key) || profile.visualStyle : styleValue(type, field.key)" :options="selectOptions(field.options)" :disabled="disabled" allow-clear @update:value="setStyle(type, field.key, $event as string | undefined)"><Input :maxlength="1000" /></AutoComplete></FormItem>
              <div class="grid gap-x-5 sm:col-span-2 sm:grid-cols-2">
                <FormItem label="语言" :name="['profile', 'languageTag']"><Select v-model:value="profile.languageTag" :options="languageOptions" :disabled="disabled" /></FormItem>
                <FormItem label="叙述视角" :name="['profile', 'writingPersona']"><AutoComplete v-model:value="profile.writingPersona" :options="selectOptions(ACCOUNT_PROFILE_OPTIONS.writingPersona)" :disabled="disabled" allow-clear><Input :maxlength="128" /></AutoComplete></FormItem>
                <FormItem v-if="type === 'article' && profile.visualStyle" label="已有配图风格"><Input.TextArea v-model:value="profile.visualStyle" :maxlength="4000" :disabled="disabled" /></FormItem>
              </div>
            </div>
          </section>
          <Descriptions v-else class="mt-5" :column="{xs:1,md:2}"><template v-for="field in ACCOUNT_STYLE_FIELDS[type].fields" :key="field.key"><Descriptions.Item v-if="styleValue(type, field.key)" :label="field.label">{{ styleValue(type, field.key) }}</Descriptions.Item></template></Descriptions>
        </TabPane>
      </Tabs>
      <Empty v-else :image="Empty.PRESENTED_IMAGE_SIMPLE" description="平台尚未配置支持的内容形式" />
      <template v-if="editable">
        <section class="mt-5"><h4 class="mb-4 text-base font-medium">长期要求</h4><div class="grid items-start gap-x-5 sm:grid-cols-2">
          <FormItem label="必须包含" :name="['profile', 'constraints', 'mustPreserve']"><Select v-model:value="profile.constraints.mustPreserve" mode="tags" :disabled="disabled" placeholder="准确名称或固定声明，回车确认" /></FormItem>
          <FormItem label="不要出现" :name="['profile', 'constraints', 'avoidTerms']"><Select v-model:value="profile.constraints.avoidTerms" mode="tags" :disabled="disabled" placeholder="具体词句，回车确认" /></FormItem>
          <FormItem label="固定表达要求" class="sm:col-span-2"><Input.TextArea :value="tail.cleanedNotes" :maxlength="8000" :auto-size="{minRows:2,maxRows:6}" :disabled="disabled" aria-label="固定表达要求" @update:value="changeBody" /></FormItem>
        </div></section>
        <section v-if="selectedType === 'article'" class="mt-5"><h4 class="mb-4 text-base font-medium">文末设置</h4><div class="grid gap-x-5 sm:grid-cols-2">
          <FormItem v-if="platformKey === 'wechat_mp'" label="关注提醒"><Switch :checked="tail.config.followEnabled" :disabled="disabled" aria-label="关注提醒" @update:checked="changeTail({followEnabled: Boolean($event)})" /></FormItem>
          <FormItem label="风险提示"><Select :value="tail.config.riskMode" :options="[{value:'auto',label:'按内容判断'},{value:'on',label:'添加提示'},{value:'off',label:'不添加'}]" :disabled="disabled" aria-label="风险提示" @update:value="changeTail({riskMode: $event as 'auto' | 'on' | 'off'})" /></FormItem>
          <FormItem v-if="platformKey === 'wechat_mp' && tail.config.followEnabled" label="关注文案"><Input :value="tail.config.followText" :maxlength="1000" :disabled="disabled" placeholder="选填" @update:value="changeTail({followText:$event})" /></FormItem>
          <FormItem v-if="tail.config.riskMode !== 'off'" label="风险文案"><Input :value="tail.config.riskText" :maxlength="1000" :disabled="disabled" placeholder="选填" @update:value="changeTail({riskText:$event})" /></FormItem>
        </div></section>
      </template>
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
