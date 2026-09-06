<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue';
import {
  Button,
  Checkbox,
  Col,
  Collapse,
  CollapsePanel,
  Form,
  FormItem,
  Input,
  InputNumber,
  Progress,
  Row,
  Segmented,
  Select,
  Space,
  Steps,
  Switch,
  Table,
  Tag,
} from 'ant-design-vue';
import { Upload, RefreshCw } from 'lucide-vue-next';
import { useVbenDrawer } from '@vben/common-ui';
import type {
  AdminChannelCreatePayload,
  AdminExecutionTask,
  AdminOpmlPreview,
  AdminSourcePreview,
} from '#/features/inspiration/api';
import {
  cancelAdminExecutionTask,
  createAdminChannel,
  getAdminExecutionTask,
  importAdminOpml,
  previewAdminOpml,
  previewAdminSource,
} from '#/features/inspiration/api';
import { inspirationTypeOptions, labelOf } from '#/features/inspiration/model';
import PlatformPicker from './platform-picker.vue';
import ChannelSourcePreview from './channel-source-preview.vue';
import ChannelFieldLabel from './channel-field-label.vue';
import {
  channelContentUseOptions,
  channelHelp,
  channelUpdateOptions,
} from '#/features/inspiration/model/channel-presentation';

const props = defineProps<{
  open: boolean;
  initialPlatformId?: number | null;
  initialPlatformKey?: string | null;
  initialPlatformName?: string | null;
}>();
const emit = defineEmits<{ 'update:open': [boolean]; created: [] }>();
const [Drawer, drawerApi] = useVbenDrawer({
  class: 'w-full! sm:w-190! sm:max-w-full!',
  closeOnClickModal: true,
  closeOnPressEscape: true,
  destroyOnClose: true,
  footer: false,
  onBeforeClose: () => !busy.value || step.value === 0,
  onOpenChange: (open) => emit('update:open', open),
  title: '新增渠道',
});
const mode = ref('rss');
const step = ref(0);
const form = reactive({
  platformId: null as number | null,
  name: '',
  url: '',
  homeUrl: '',
  description: '',
  inspirationType: 'article',
  collectPolicy: 'on_follow',
  interval: 1800,
  priority: 100,
  sortWeight: 0,
  catalogVisible: true,
  followable: true,
  lifecycle: 'active',
  compliance: 'allowed',
});
const selectors = reactive<Record<string, string>>({});
const selectorFields = [
  ['itemSelector', '条目容器'],
  ['titleSelector', '标题'],
  ['titleAttribute', '标题属性'],
  ['urlSelector', '链接'],
  ['urlAttribute', '链接属性'],
  ['summarySelector', '摘要'],
  ['summaryAttribute', '摘要属性'],
  ['detailContentSelector', '详情正文选择器'],
  ['encoding', '网页编码'],
  ['publishedAtSelector', '发布时间'],
  ['publishedAtAttribute', '时间属性'],
  ['imageSelector', '图片'],
  ['imageAttribute', '图片属性'],
];
const preview = ref<AdminSourcePreview | null>(null);
const opml = ref<AdminOpmlPreview | null>(null);
const selected = ref<string[]>([]);
const platforms = ref<Record<string, number | null>>({});
const platformNames = ref<Record<string, string>>({});
const busy = ref(false);
const error = ref('');
const fileInput = ref<HTMLInputElement>();
const fileName = ref('');
const job = ref<AdminExecutionTask | null>(null);
const jobId = ref<number | null>(null);
const opmlKeyword = ref('');
let poll: ReturnType<typeof setTimeout> | undefined;
let requestId = 0;
let applyingPreview = false;
const feedCandidates = computed<string[]>(() => {
  try {
    const candidates = JSON.parse(
      preview.value?.configJson || '{}',
    ).feedCandidates;
    return Array.isArray(candidates)
      ? candidates.filter((url) => typeof url === 'string')
      : [];
  } catch {
    return [];
  }
});
const activeJob = computed(() =>
  ['queued', 'running'].includes(job.value?.status || ''),
);
const result = computed(() => {
  try {
    return JSON.parse(job.value?.outputJson || '{}') as {
      total?: number;
      succeeded?: number;
      failed?: number;
      skipped?: number;
      unprocessed?: number;
      results?: {
        itemKey: string;
        title: string;
        status: string;
        reason?: string;
        channelId?: number;
      }[];
    };
  } catch {
    return {};
  }
});
const opmlItems = computed(
  () =>
    opml.value?.items.filter((item) =>
      `${item.title} ${item.folderPath} ${item.feedUrl}`
        .toLowerCase()
        .includes(opmlKeyword.value.toLowerCase()),
    ) || [],
);
const allSelected = computed(
  () =>
    opmlItems.value.some((item) => item.status === 'ready') &&
    opmlItems.value
      .filter((item) => item.status === 'ready')
      .every((item) => selected.value.includes(item.itemKey)),
);
const pagination = {
  defaultPageSize: 10,
  showSizeChanger: true,
  pageSizeOptions: ['10', '20', '30', '50', '100'],
  showTotal: (total: number) => `共 ${total} 条`,
};
const sourceReady = computed(() =>
  mode.value === 'opml'
    ? Boolean(opml.value && selected.value.length)
    : Boolean(
        preview.value &&
        ['feed_ready', 'feed_discovered'].includes(preview.value.status),
      ),
);
const opmlColumns = [
  { key: 'selection', width: 44 },
  { title: '渠道', dataIndex: 'title', width: 180, ellipsis: true },
  { title: '目录', dataIndex: 'folderPath', width: 140, ellipsis: true },
  { title: 'RSS 地址', dataIndex: 'feedUrl', width: 250, ellipsis: true },
  { title: '所属平台', key: 'platform', width: 240 },
  { title: '状态', key: 'status', width: 96 },
];
const opmlStatusLabels: Record<string, string> = {
  ready: '可导入',
  existing: '已存在',
  duplicate: '文件内重复',
  blocked: '私有来源',
  invalid: '无效地址',
};

function payload(): AdminChannelCreatePayload {
  return {
    platformId: form.platformId,
    channelKey: '',
    channelName: form.name.trim(),
    channelDescription: form.description.trim(),
    sourceMode: mode.value === 'html' ? 'html' : 'rss',
    sourceKind: mode.value === 'html' ? 'html' : 'rss',
    collectMode: mode.value === 'html' ? 'html' : 'rss',
    adapterCode: mode.value === 'html' ? 'generic_html' : 'generic_rss',
    sourceUrl: form.url.trim(),
    homeUrl: form.homeUrl.trim(),
    configJson: JSON.stringify(selectors),
    templateSchemaJson: '{}',
    entryType: 'executable_channel',
    subscriptionEnabled: true,
    hotlistEnabled: false,
    primaryHotlist: false,
    recommendedInspirationType: form.inspirationType,
    collectPolicy: form.collectPolicy,
    refreshIntervalSeconds: form.interval,
    priority: form.priority,
    heatWeight: 1,
    sortWeight: form.sortWeight,
    subscriptionCatalogVisible: form.catalogVisible,
    followable: form.followable,
    lifecycleStatus: form.lifecycle,
    complianceStatus: form.compliance,
  };
}

watch(
  () => props.open,
  (open) => {
    if (open) drawerApi.open();
    else drawerApi.setState({ isOpen: false });
    requestId++;
    clearTimeout(poll);
    busy.value = false;
    if (!open) return;
    Object.assign(form, {
      platformId: props.initialPlatformId ?? null,
      name: '',
      url: '',
      homeUrl: '',
      description: '',
      inspirationType: 'article',
      collectPolicy: 'on_follow',
      interval: 1800,
      priority: 100,
      sortWeight: 0,
      catalogVisible: true,
      followable: true,
      lifecycle: 'active',
      compliance: 'allowed',
    });
    mode.value = 'rss';
    step.value = 0;
    preview.value = null;
    opml.value = null;
    selected.value = [];
    platforms.value = {};
    platformNames.value = {};
    error.value = '';
    busy.value = false;
    opmlKeyword.value = '';
    job.value = null;
    jobId.value = null;
    fileName.value = '';
    Object.keys(selectors).forEach((key) => delete selectors[key]);
  },
  { immediate: true },
);
watch(busy, (submitting) => drawerApi.setState({ submitting }), {
  immediate: true,
});
watch(
  [mode, () => form.url, () => JSON.stringify(selectors)],
  () => {
    if (applyingPreview) return;
    requestId++;
    busy.value = false;
    preview.value = null;
    error.value = '';
  },
  { flush: 'sync' },
);
watch([() => form.lifecycle, () => form.compliance], () => {
  if (form.lifecycle !== 'active' || form.compliance !== 'allowed')
    form.catalogVisible = false;
});

async function previewSource() {
  if (busy.value) return;
  const current = ++requestId;
  busy.value = true;
  error.value = '';
  try {
    const response = await previewAdminSource(payload());
    if (current !== requestId) return;
    const metadata = JSON.parse(response.configJson);
    applyingPreview = true;
    if (mode.value === 'html') Object.assign(selectors, metadata);
    form.url = response.normalizedUrl;
    applyingPreview = false;
    if (!form.name) form.name = response.suggestedName;
    if (!form.homeUrl) form.homeUrl = metadata.feedHomeUrl || '';
    if (!form.description) form.description = metadata.feedDescription || '';
    if (metadata.feedRecommendedType)
      form.inspirationType = metadata.feedRecommendedType;
    preview.value = response;
  } catch (reason) {
    if (current === requestId)
      error.value = reason instanceof Error ? reason.message : '来源预览失败';
  } finally {
    if (current === requestId) busy.value = false;
  }
}

async function chooseFile(event: Event) {
  if (busy.value) return;
  const current = ++requestId;
  const file = (event.target as HTMLInputElement).files?.[0];
  if (!file) return;
  if (file.size > 5 * 1024 * 1024) {
    error.value = '文件不能超过 5 MB';
    return;
  }
  busy.value = true;
  error.value = '';
  opml.value = null;
  selected.value = [];
  platforms.value = {};
  platformNames.value = {};
  try {
    const response = await previewAdminOpml(file);
    if (current !== requestId) return;
    opml.value = response;
    selected.value = opml.value.items
      .filter((item) => item.status === 'ready')
      .map((item) => item.itemKey);
    fileName.value = file.name;
  } catch (reason) {
    if (current === requestId)
      error.value = reason instanceof Error ? reason.message : 'OPML 解析失败';
  } finally {
    if (current === requestId) busy.value = false;
    (event.target as HTMLInputElement).value = '';
  }
}

async function loadJob() {
  if (!jobId.value) return;
  clearTimeout(poll);
  const current = requestId;
  try {
    const response = await getAdminExecutionTask(jobId.value);
    if (current !== requestId) return;
    if (!response.task) throw new Error('未读取到导入进度，请刷新重试');
    job.value = response.task;
    if (!activeJob.value) emit('created');
  } catch (reason) {
    error.value = reason instanceof Error ? reason.message : '导入状态加载失败';
  }
  if (current === requestId && activeJob.value)
    poll = setTimeout(() => void loadJob(), 3000);
}

async function submit() {
  if (busy.value) return;
  if (!sourceReady.value) {
    error.value = '请先验证当前来源并确认内容';
    step.value = 0;
    return;
  }
  if (mode.value !== 'opml' && !form.name.trim()) {
    error.value = '请填写渠道名称';
    return;
  }
  if (
    mode.value === 'opml'
      ? selected.value.some((key) => !platforms.value[key] && !form.platformId)
      : !form.platformId
  ) {
    error.value = '请为每个渠道指定平台或设置默认平台';
    return;
  }
  if (
    !Number.isInteger(form.interval) ||
    form.interval < 60 ||
    !Number.isInteger(form.priority) ||
    form.priority < 0 ||
    !Number.isInteger(form.sortWeight)
  ) {
    error.value = '请填写有效的采集间隔、优先级和排序值';
    return;
  }
  if (
    form.catalogVisible &&
    (form.lifecycle !== 'active' || form.compliance !== 'allowed')
  ) {
    error.value = '公开目录需要归属平台、正常运行且合规允许';
    return;
  }
  busy.value = true;
  error.value = '';
  try {
    if (mode.value === 'opml') {
      if (!opml.value || !selected.value.length)
        throw new Error('请选择要导入的渠道');
      const response = await importAdminOpml({
        previewToken: opml.value.previewToken,
        selectedKeys: selected.value,
        defaults: payload(),
        platformOverrides: Object.fromEntries(
          selected.value
            .filter((key) => platforms.value[key])
            .map((key) => [key, platforms.value[key] as number]),
        ),
      });
      if (!response.accepted || !response.jobId)
        throw new Error(response.message || '导入未能开始');
      jobId.value = response.jobId;
      job.value = { status: response.jobStatus || 'queued' };
      await loadJob();
    } else {
      await createAdminChannel(payload());
      emit('created');
      emit('update:open', false);
    }
  } catch (reason) {
    error.value = reason instanceof Error ? reason.message : '渠道创建失败';
  } finally {
    busy.value = false;
  }
}

async function cancelImport() {
  if (!jobId.value) return;
  busy.value = true;
  try {
    await cancelAdminExecutionTask(jobId.value);
    clearTimeout(poll);
    await loadJob();
  } catch (reason) {
    error.value = reason instanceof Error ? reason.message : '取消失败';
  } finally {
    busy.value = false;
  }
}
function toggleItem(key: string, checked: boolean) {
  selected.value = checked
    ? [...selected.value, key]
    : selected.value.filter((value) => value !== key);
}
function selectAll(checked: boolean) {
  const next = new Set(selected.value);
  opmlItems.value
    .filter((item) => item.status === 'ready')
    .forEach((item) =>
      checked ? next.add(item.itemKey) : next.delete(item.itemKey),
    );
  selected.value = [...next];
}
function close() {
  if (!busy.value || step.value === 0) {
    clearTimeout(poll);
    requestId++;
    void drawerApi.close();
  }
}
async function next() {
  if (busy.value) return;
  if (!sourceReady.value && mode.value !== 'opml') await previewSource();
  if (sourceReady.value) step.value = 1;
}
onBeforeUnmount(() => {
  clearTimeout(poll);
  requestId++;
});
</script>

<template>
  <Drawer>
    <p v-if="error" role="alert" class="mb-4 text-sm text-red-600">
      {{ error }}
    </p>
    <template v-if="jobId">
      <div class="mb-4 flex items-center justify-between">
        <span>导入结果</span><Tag>{{ labelOf(job?.status) }}</Tag>
      </div>
      <p class="mb-4">{{ job?.message }}</p>
      <div class="mb-4 flex gap-6">
        <span>创建 {{ result.succeeded ?? 0 }}</span
        ><span>跳过 {{ result.skipped ?? 0 }}</span
        ><span>失败 {{ result.failed ?? 0 }}</span
        ><span v-if="result.unprocessed">未处理 {{ result.unprocessed }}</span>
      </div>
      <Progress
        v-if="activeJob"
        status="active"
        :percent="
          result.total
            ? Math.round(
                (((result.succeeded || 0) +
                  (result.failed || 0) +
                  (result.skipped || 0)) *
                  100) /
                  result.total,
              )
            : 0
        "
      />
      <Table
        :scroll="{ x: 680 }"
        :columns="[
          { title: '渠道', dataIndex: 'title' },
          { title: '结果', key: 'status', width: 120 },
          { title: '原因', dataIndex: 'reason' },
        ]"
        :data-source="result.results || []"
        row-key="itemKey"
        :pagination="pagination"
      >
        <template #bodyCell="{ column, record }"
          ><template v-if="column.key === 'status'">{{
            labelOf(record.status)
          }}</template></template
        >
      </Table>
    </template>
    <Form v-else layout="vertical" :disabled="busy">
      <div class="mb-6">
        <Steps
          size="small"
          :current="step"
          :items="[{ title: '验证来源' }, { title: '渠道设置' }]"
        />
      </div>
      <section v-show="step === 0">
        <div class="mb-6">
          <Segmented
            v-model:value="mode"
            :disabled="busy"
            class="w-full"
            block
            :options="[
              { label: 'RSS 地址', value: 'rss' },
              { label: 'OPML 导入', value: 'opml' },
              { label: 'HTML 转 RSS', value: 'html' },
            ]"
          />
        </div>
        <template v-if="mode === 'opml'">
          <input
            ref="fileInput"
            type="file"
            accept=".opml,.xml,text/xml,application/xml"
            class="hidden"
            @change="chooseFile"
          />
          <Space class="mb-4"
            ><Button :loading="busy" @click="fileInput?.click()"
              ><template #icon><Upload :size="16" /></template>选择 OPML</Button
            ><span>{{ fileName }}</span></Space
          >
          <template v-if="opml">
            <div class="mb-3 flex flex-wrap items-center gap-4">
              <Checkbox :checked="allSelected" @update:checked="selectAll"
                >全选当前结果</Checkbox
              ><span
                >已选 {{ selected.length }} / {{ opml.importableCount }}</span
              ><span>已存在 {{ opml.existingCount }}</span
              ><span>重复 {{ opml.duplicateCount }}</span>
              <span v-if="opml.invalidCount">无效 {{ opml.invalidCount }}</span>
            </div>
            <Input.Search
              v-model:value="opmlKeyword"
              allow-clear
              class="mb-3"
              placeholder="搜索名称、目录、地址"
            />
            <Table
              size="small"
              :scroll="{ x: 950, y: 360 }"
              :columns="opmlColumns"
              :data-source="opmlItems"
              :pagination="pagination"
              row-key="itemKey"
            >
              <template #bodyCell="{ column, record }">
                <Checkbox
                  v-if="column.key === 'selection'"
                  :aria-label="`选择 ${record.title}`"
                  :checked="selected.includes(record.itemKey)"
                  :disabled="record.status !== 'ready'"
                  @update:checked="toggleItem(record.itemKey, $event)"
                />
                <PlatformPicker
                  v-else-if="
                    column.key === 'platform' && record.status === 'ready'
                  "
                  v-model="platforms[record.itemKey]"
                  :initial-platform-name="platformNames[record.itemKey]"
                  :disabled="busy"
                  :placeholder="form.platformId ? '使用默认平台' : '请选择平台'"
                  @selected="
                    platformNames[record.itemKey] = $event?.platformName || ''
                  "
                />
                <span
                  v-else-if="column.key === 'status'"
                  :title="record.reason"
                  >{{ opmlStatusLabels[record.status] }}</span
                >
              </template>
            </Table>
          </template>
        </template>
        <template v-else>
          <FormItem html-for="admin-channel-source-url" required>
            <template #label
              ><ChannelFieldLabel
                :label="mode === 'html' ? '网页地址' : 'RSS 地址'"
                :help="
                  mode === 'html'
                    ? '从网页列表提取内容生成订阅源。先识别并预览；只有无法自动识别时才需要修改网页解析规则。'
                    : '填写公开 RSS、Atom、RSSHub 地址，也可填写网站地址查找订阅源。验证通过后才能创建，不会自动替管理员订阅。'
                "
            /></template>
            <Input
              id="admin-channel-source-url"
              v-model:value="form.url"
              placeholder="https:// 或 rsshub://"
          /></FormItem>
          <Collapse v-if="mode === 'html'" class="mb-4" ghost
            ><CollapsePanel key="selectors" header="网页解析规则">
              <Row :gutter="24"
                ><Col
                  v-for="[key, label] in selectorFields"
                  :key="key"
                  :xs="24"
                  :sm="12"
                  ><FormItem
                    :label="label"
                    :html-for="`admin-html-${key}`"
                    :tooltip="
                      key?.includes('Attribute')
                        ? '读取匹配元素的属性，例如 href 或 src；留空使用该字段的默认规则。'
                        : key === 'encoding'
                          ? '网页字符编码，通常无需填写；中文乱码时由技术人员确认编码。'
                          : '使用 CSS 选择器定位网页中的对应内容；留空使用自动识别或默认规则，修改后必须重新预览。'
                    "
                    ><Input
                      v-if="key"
                      :id="`admin-html-${key}`"
                      v-model:value="selectors[key]"
                      :maxlength="512" /></FormItem></Col
              ></Row> </CollapsePanel
          ></Collapse>
          <Button
            class="mb-4"
            :loading="busy"
            :disabled="!form.url"
            @click="previewSource"
            >{{ mode === 'html' ? '识别并预览网页' : '验证来源' }}</Button
          >
          <template v-if="preview">
            <FormItem
              v-if="feedCandidates.length > 1"
              label="发现的订阅源"
              tooltip="同一网站可能提供多个订阅地址。选择需要的内容源后会重新验证。"
            >
              <Select
                :value="form.url"
                :options="
                  feedCandidates.map((url) => ({ label: url, value: url }))
                "
                @change="
                  form.url = String($event);
                  previewSource();
                "
              />
            </FormItem>
            <p v-if="preview.status === 'html_convertible'" class="mb-4">
              未发现 RSS 地址。<Button type="link" @click="mode = 'html'"
                >转为 HTML 解析</Button
              >
            </p>
            <ChannelSourcePreview
              v-else
              :preview="preview"
              v-model:type="form.inspirationType"
            />
          </template>
        </template>
      </section>
      <section v-show="step === 1">
        <div
          class="mb-5 flex min-w-0 items-center justify-between gap-3 border-b pb-4"
        >
          <div class="min-w-0">
            <div class="font-medium">
              {{
                mode === 'opml'
                  ? fileName
                  : preview?.suggestedName || '已验证来源'
              }}
            </div>
            <div class="mt-1 break-all text-xs text-muted-foreground">
              {{
                mode === 'opml' ? `已选择 ${selected.length} 个渠道` : form.url
              }}
            </div>
          </div>
          <Button type="link" :disabled="busy" @click="step = 0"
            >修改来源</Button
          >
        </div>
        <h3 class="mb-4 text-base font-semibold">基本信息</h3>
        <Row :gutter="24">
          <Col :span="24">
            <FormItem>
              <template #label
                ><ChannelFieldLabel
                  label="渠道用途"
                  :help="channelHelp.createCapability"
              /></template>
              <Tag>订阅渠道</Tag>
            </FormItem>
          </Col>
          <Col :xs="24" :sm="12"
            ><FormItem :required="mode !== 'opml'">
              <template #label
                ><ChannelFieldLabel
                  :label="mode === 'opml' ? '默认平台' : '所属平台'"
                  :help="channelHelp.platform"
              /></template>
              <PlatformPicker
                v-model="form.platformId"
                :initial-platform-key="initialPlatformKey"
                :initial-platform-name="initialPlatformName" /></FormItem
          ></Col>
          <Col v-if="mode !== 'opml'" :xs="24" :sm="12">
            <FormItem label="渠道名称" required>
              <Input v-model:value="form.name" :maxlength="255" />
            </FormItem>
          </Col>
          <Col :xs="24" :sm="12"
            ><FormItem>
              <template #label
                ><ChannelFieldLabel label="灵感类型" :help="channelHelp.type"
              /></template>
              <Select
                v-model:value="form.inspirationType"
                :options="inspirationTypeOptions" /></FormItem
          ></Col>
          <Col v-if="mode !== 'opml'" :xs="24" :sm="12">
            <FormItem label="渠道主页"
              ><Input v-model:value="form.homeUrl" placeholder="https://"
            /></FormItem>
          </Col>
          <Col v-if="mode !== 'opml'" :span="24">
            <FormItem label="渠道描述">
              <Input.TextArea
                v-model:value="form.description"
                :rows="2"
                :maxlength="4000"
              />
            </FormItem>
          </Col>
        </Row>
        <h3 class="mb-4 border-t pt-5 text-base font-semibold">
          前台服务与采集
        </h3>
        <Row :gutter="24">
          <Col :xs="24" :sm="12"
            ><FormItem>
              <template #label
                ><ChannelFieldLabel label="更新方式" :help="channelHelp.policy"
              /></template>
              <Select
                v-model:value="form.collectPolicy"
                :options="channelUpdateOptions" /></FormItem
          ></Col>
          <Col v-if="form.collectPolicy !== 'manual'" :xs="24" :sm="12"
            ><FormItem>
              <template #label
                ><ChannelFieldLabel
                  label="更新间隔（秒）"
                  :help="channelHelp.interval"
              /></template>
              <InputNumber
                v-model:value="form.interval"
                class="w-full"
                :min="60"
                :precision="0" /></FormItem
          ></Col>
          <Col :xs="24" :sm="12"
            ><FormItem>
              <template #label
                ><ChannelFieldLabel
                  label="创建状态"
                  :help="channelHelp.lifecycle"
              /></template>
              <Select
                v-model:value="form.lifecycle"
                :options="[
                  { label: '保存为候选', value: 'candidate' },
                  { label: '启用渠道', value: 'active' },
                  { label: '创建后暂停', value: 'paused' },
                ]" /></FormItem
          ></Col>
          <Col :xs="24" :sm="12"
            ><FormItem>
              <template #label
                ><ChannelFieldLabel
                  label="订阅目录显示"
                  :help="channelHelp.subscriptionCatalog"
              /></template>
              <Switch
                v-model:checked="form.catalogVisible"
                :disabled="
                  form.lifecycle !== 'active' || form.compliance !== 'allowed'
                " /></FormItem
          ></Col>
          <Col :xs="24" :sm="12"
            ><FormItem>
              <template #label
                ><ChannelFieldLabel
                  label="允许新订阅"
                  :help="channelHelp.followable"
              /></template>
              <Switch v-model:checked="form.followable" /></FormItem
          ></Col>
        </Row>
        <details class="border-t py-4">
          <summary class="cursor-pointer text-sm font-semibold">
            高级运营设置
          </summary>
          <Row class="mt-4" :gutter="24">
            <Col v-if="form.collectPolicy !== 'manual'" :xs="24" :sm="12">
              <FormItem>
                <template #label
                  ><ChannelFieldLabel
                    label="采集优先顺序"
                    :help="channelHelp.priority"
                /></template>
                <InputNumber
                  v-model:value="form.priority"
                  class="w-full"
                  :min="0"
                  :precision="0"
                />
              </FormItem>
            </Col>
            <Col :xs="24" :sm="12">
              <FormItem>
                <template #label
                  ><ChannelFieldLabel label="目录排序" :help="channelHelp.sort"
                /></template>
                <InputNumber
                  v-model:value="form.sortWeight"
                  class="w-full"
                  :precision="0"
                />
              </FormItem>
            </Col>
            <Col :xs="24" :sm="12">
              <FormItem>
                <template #label
                  ><ChannelFieldLabel
                    label="内容使用状态"
                    :help="channelHelp.compliance"
                /></template>
                <Select
                  v-model:value="form.compliance"
                  :options="channelContentUseOptions"
                />
              </FormItem>
            </Col>
          </Row>
        </details>
      </section>
    </Form>
    <template #extra>
      <Space wrap
        ><Button :disabled="busy" @click="close">{{
          jobId ? '关闭' : '取消'
        }}</Button>
        <template v-if="jobId"
          ><Button :loading="busy" @click="loadJob"
            ><template #icon><RefreshCw :size="16" /></template>刷新</Button
          ><Button v-if="activeJob" danger :loading="busy" @click="cancelImport"
            >取消导入</Button
          ></template
        >
        <Button
          v-else-if="step === 0"
          type="primary"
          :loading="busy"
          :disabled="mode === 'opml' ? !selected.length : !form.url.trim()"
          @click="next"
          >下一步</Button
        >
        <Button
          v-else
          type="primary"
          :loading="busy"
          :disabled="!sourceReady"
          @click="submit"
          >{{ mode === 'opml' ? '开始导入' : '创建' }}</Button
        >
      </Space>
    </template>
  </Drawer>
</template>
