<script setup lang="ts">
import type {
  AdminChannel,
  AdminChannelConfigSchema,
  AdminChannelRepair,
  AdminRun,
  AdminRunEvidence,
} from '#/features/inspiration/api';
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue';
import { useVbenDrawer } from '@vben/common-ui';
import {
  Button,
  Empty,
  Space,
  Spin,
  Table,
  Tag,
  Tooltip,
  message,
} from 'ant-design-vue';
import { Copy, Download, RefreshCw, XCircle } from 'lucide-vue-next';
import {
  cancelAdminExecutionTask,
  getAdminChannelRepair,
  getAdminRunEvidence,
  listAdminChannelRepairs,
  listAdminRuns,
} from '#/features/inspiration/api';
import {
  formatAdminText,
  formatAdminTime,
  labelOf,
  runResultNote,
} from '#/features/inspiration/model';
import { channelRecoveryReport } from '#/features/inspiration/model/channel-diagnosis';
import {
  repairActionLabel,
  repairResultNote,
  repairStatusLabel,
} from '#/features/inspiration/model/channel-presentation';
import ChannelFieldLabel from './channel-field-label.vue';

const props = defineProps<{
  open: boolean;
  channel: AdminChannel | null;
  config: AdminChannelConfigSchema | null;
  repairId: number | null;
  jobId: number | null;
  canVerify: boolean;
  actionDisabled: boolean;
}>();
const emit = defineEmits<{
  'update:open': [boolean];
  changed: [];
  verify: [];
  edit: [];
  run: [AdminRun];
}>();
const record = ref<AdminChannelRepair | null>(null);
const rows = ref<AdminRun[]>([]);
const total = ref(0);
const page = ref(1);
const pageSize = ref(10);
const loading = ref(false);
const canceling = ref(false);
const error = ref('');
const actionError = ref('');
const runsLoading = ref(false);
const runsError = ref('');
const technical = ref<HTMLDetailsElement | null>(null);
const selectedRun = ref<AdminRun | null>(null);
const evidence = ref<AdminRunEvidence | null>(null);
const evidenceLoading = ref(false);
const evidenceError = ref('');
let requestId = 0;
let runsRequestId = 0;
let evidenceRequestId = 0;
const active = computed(() =>
  ['queued', 'running'].includes(record.value?.status || ''),
);
const passed = computed(() =>
  ['completed', 'succeeded'].includes(record.value?.status || ''),
);
const resultNote = computed(() =>
  record.value ? repairResultNote(record.value) : '',
);
const missingEnablement = computed(
  () =>
    passed.value &&
    record.value?.action === 'validate_enable' &&
    record.value.enabled == null,
);
const statusColor = computed(() =>
  passed.value
    ? 'green'
    : active.value
      ? 'blue'
      : ['failed', 'timeout'].includes(record.value?.status || '')
        ? 'red'
        : 'default',
);
const report = computed(() =>
  [
    '渠道检查修复报告',
    `渠道：${props.channel?.channelName || '-'}`,
    `检查时间：${formatAdminTime(record.value?.submittedTime)}`,
    `检查方式：${record.value ? repairActionLabel(record.value.action) : '-'}`,
    `检查结果：${repairStatusLabel(record.value?.status)}`,
    ...(resultNote.value ? [`补充说明：${resultNote.value}`] : []),
    `检查记录：${record.value?.repairId} / 执行标识：${record.value?.jobId || '-'}`,
    `操作人 ID：${record.value?.operatorUserId || '-'}`,
    `开始时间：${formatAdminTime(record.value?.startedTime)}`,
    `完成时间：${formatAdminTime(record.value?.finishedTime)}`,
    `复用已有检查：${record.value?.reused ? '是' : '否'}`,
    `结果说明：${formatAdminText(record.value?.message, '-')}`,
    `状态码：${record.value?.statusCode || '-'} / ${formatAdminText(record.value?.errorCode, '-')}`,
    `处理记录：${formatAdminText(record.value?.reason, '-')}`,
    `数据读取：${error.value || runsError.value || '已加载'}${loading.value || runsLoading.value ? '（刷新中，以下为已加载数据）' : ''}`,
    `本次采集记录：仅含第 ${page.value} 页 ${rows.value.length} 条，共 ${total.value} 条，不是全部批次报告。`,
    ...rows.value.map((run) =>
      [
        `批次 ${run.recordId}：${formatAdminTime(run.startedTime)} / ${labelOf(run.status)}`,
        `有效 ${run.validCount ?? '-'} / 新增 ${run.insertedCount ?? '-'} / 更新 ${run.updatedCount ?? '-'}`,
        `错误码：${formatAdminText(run.errorCode, '-')} / 说明：${formatAdminText(run.errorMessage, '') || formatAdminText(run.statusReason, '-')}`,
        `诊断摘要：${formatAdminText(run.diagnosticSummary, '-')}`,
      ].join('\n'),
    ),
    `已选证据批次：${selectedRun.value?.recordId || '未选择'}`,
    `证据读取：${evidenceError.value || (evidenceLoading.value ? '加载中' : evidence.value ? '已加载' : '未加载')}`,
    `证据状态：${evidence.value ? (evidence.value.available ? '保留期内（未校验文件可读性）' : labelOf(evidence.value.unavailableReasonCode, '不可用')) : '-'}`,
    `证据保留到：${formatAdminTime(evidence.value?.expiresTime)}`,
    `证据摘要：${formatAdminText(evidence.value?.diagnosticSummary, '-')}`,
    '渠道当前状态（不是历史配置快照）：',
    props.channel ? channelRecoveryReport(props.channel) : '',
  ].join('\n'),
);
const columns = [
  {
    key: 'startedTime',
    dataIndex: 'startedTime',
    title: '采集时间',
    width: 170,
  },
  { key: 'status', dataIndex: 'status', title: '结果', width: 90 },
  { key: 'validCount', dataIndex: 'validCount', title: '有效内容', width: 90 },
  { key: 'changes', title: '内容变化', width: 140 },
  { key: 'evidence', title: '排查', width: 90 },
];
const [Drawer, drawerApi] = useVbenDrawer({
  class: 'w-full! sm:w-190! sm:max-w-full!',
  title: '检查修复详情',
  closeOnClickModal: true,
  closeOnPressEscape: true,
  destroyOnClose: true,
  footer: false,
  onOpenChange: (open) => emit('update:open', open),
});

async function load() {
  const request = ++requestId;
  if (!props.open || !props.channel) return;
  loading.value = true;
  error.value = '';
  runsError.value = '';
  try {
    const channelId = props.channel.channelId;
    const previousActive = active.value;
    const result = props.repairId || record.value?.repairId;
    const current = result
      ? await getAdminChannelRepair(channelId, result)
      : (
          await listAdminChannelRepairs(channelId, {
            jobId: props.jobId,
            limit: 1,
            offset: 0,
          })
        ).records[0];
    if (request !== requestId) return;
    if (!current) throw new Error('未找到检查修复记录，请刷新重试');
    record.value = current;
    if (previousActive && !active.value) emit('changed');
    if (!runsLoading.value || (previousActive && !active.value))
      void loadRuns();
  } catch {
    if (request === requestId)
      error.value = record.value
        ? '刷新结果失败，以下为上次读取的记录，请重试。'
        : '检查记录加载失败，请重试。';
  } finally {
    if (request === requestId) loading.value = false;
  }
}
async function loadRuns() {
  const request = ++runsRequestId;
  const channelId = props.channel?.channelId;
  const jobId = record.value?.jobId;
  runsError.value = '';
  if (!channelId || !jobId || record.value?.action === 'validate') {
    rows.value = [];
    total.value = 0;
    runsLoading.value = false;
    clearEvidence();
    return;
  }
  runsLoading.value = true;
  try {
    const batches = await listAdminRuns({
      channelId,
      jobId,
      limit: pageSize.value,
      offset: (page.value - 1) * pageSize.value,
    });
    if (request !== runsRequestId) return;
    rows.value = batches.records;
    total.value = batches.totalCount;
    if (selectedRun.value) {
      const updated = rows.value.find(
        (row) => row.recordId === selectedRun.value?.recordId,
      );
      if (!updated) clearEvidence();
      else if (JSON.stringify(updated) !== JSON.stringify(selectedRun.value)) {
        clearEvidence();
        selectedRun.value = updated;
      }
    }
  } catch {
    if (request === runsRequestId)
      runsError.value =
        '本次采集记录加载失败，请重试；已展示的数据为上次读取结果。';
  } finally {
    if (request === runsRequestId) runsLoading.value = false;
  }
}
function clearEvidence() {
  evidenceRequestId++;
  selectedRun.value = null;
  evidence.value = null;
  evidenceLoading.value = false;
  evidenceError.value = '';
}
watch(
  [
    () => props.open,
    () => props.channel?.channelId,
    () => props.repairId,
    () => props.jobId,
  ],
  () => {
    requestId++;
    runsRequestId++;
    if (props.open) drawerApi.open();
    else drawerApi.close();
    record.value = null;
    rows.value = [];
    total.value = 0;
    page.value = 1;
    loading.value = false;
    error.value = '';
    actionError.value = '';
    runsLoading.value = false;
    runsError.value = '';
    clearEvidence();
    if (technical.value) technical.value.open = false;
    void load();
  },
  { immediate: true },
);
const poll = window.setInterval(() => {
  if (
    props.open &&
    active.value &&
    !loading.value &&
    document.visibilityState === 'visible'
  )
    void load();
}, 3000);
function changePage(pagination: { current?: number; pageSize?: number }) {
  page.value = pagination.current || 1;
  pageSize.value = pagination.pageSize || 10;
  rows.value = [];
  clearEvidence();
  void loadRuns();
}
async function loadEvidence(run: AdminRun) {
  selectedRun.value = run;
  if (technical.value) technical.value.open = true;
  const request = ++evidenceRequestId;
  evidence.value = null;
  evidenceLoading.value = true;
  evidenceError.value = '';
  await nextTick();
  if (request !== evidenceRequestId) return;
  technical.value?.scrollIntoView?.({ block: 'start' });
  try {
    const result = await getAdminRunEvidence(run.recordId);
    if (request === evidenceRequestId) evidence.value = result;
  } catch {
    if (request === evidenceRequestId)
      evidenceError.value = '本批次证据加载失败，请重试';
  } finally {
    if (request === evidenceRequestId) evidenceLoading.value = false;
  }
}
async function cancel() {
  if (
    !record.value?.jobId ||
    !active.value ||
    canceling.value ||
    record.value.cancelRequested
  )
    return;
  canceling.value = true;
  actionError.value = '';
  const context = record.value.repairId;
  try {
    await cancelAdminExecutionTask(record.value.jobId);
    if (context !== record.value?.repairId || !props.open) return;
    await load();
    emit('changed');
  } catch {
    if (context === record.value?.repairId)
      actionError.value = '取消检查失败，请重试';
  } finally {
    canceling.value = false;
  }
}
async function copyReport() {
  try {
    await navigator.clipboard.writeText(report.value);
    message.success('排查报告已复制');
  } catch {
    message.error('复制失败，请下载报告');
  }
}
function downloadReport() {
  const url = URL.createObjectURL(
    new Blob([report.value], { type: 'text/plain;charset=utf-8' }),
  );
  const link = document.createElement('a');
  link.href = url;
  link.download = `channel-${props.channel?.channelId}-repair-${record.value?.repairId}.txt`;
  link.click();
  window.setTimeout(() => URL.revokeObjectURL(url), 1000);
}
onBeforeUnmount(() => {
  requestId++;
  runsRequestId++;
  evidenceRequestId++;
  window.clearInterval(poll);
});
</script>

<template>
  <Drawer>
    <Spin :spinning="loading && !record">
      <div class="repair-detail flex min-w-0 flex-col gap-5">
        <div class="flex flex-wrap items-center justify-between gap-3">
          <div class="flex min-w-0 flex-wrap items-center gap-2">
            <span class="min-w-0 break-words font-medium">{{
              channel?.channelName
            }}</span>
            <Tag
              v-if="record"
              :color="statusColor"
              role="status"
              aria-label="检查结果"
              >{{ repairStatusLabel(record.status) }}</Tag
            >
          </div>
          <Button :loading="loading" @click="load"
            ><template #icon><RefreshCw :size="15" /></template>刷新结果</Button
          >
        </div>
        <p v-if="error" role="alert" class="m-0 text-sm text-red-600">
          {{ error }}
        </p>
        <template v-if="record">
          <section aria-label="检查信息" class="space-y-4">
            <p
              v-if="resultNote && !missingEnablement"
              class="m-0 text-sm text-muted-foreground"
            >
              {{ resultNote }}
            </p>
            <Button
              v-if="active"
              danger
              :loading="canceling"
              :disabled="record.cancelRequested"
              @click="cancel"
            >
              <template #icon><XCircle :size="15" /></template
              >{{ record.cancelRequested ? '取消中' : '取消检查' }}
            </Button>
            <p v-if="actionError" role="alert" class="m-0 text-sm text-red-600">
              {{ actionError }}
            </p>
            <dl class="repair-facts sm:grid-cols-3!">
              <div>
                <dt>检查方式</dt>
                <dd>{{ repairActionLabel(record.action) }}</dd>
              </div>
              <div>
                <dt>发起时间</dt>
                <dd>{{ formatAdminTime(record.submittedTime) }}</dd>
              </div>
              <div>
                <dt>完成时间</dt>
                <dd>
                  {{
                    record.finishedTime
                      ? formatAdminTime(record.finishedTime)
                      : active
                        ? '尚未结束'
                        : '未记录'
                  }}
                </dd>
              </div>
              <div
                v-if="
                  record.action === 'verify_recovery' &&
                  formatAdminText(record.reason, '')
                "
                class="sm:col-span-3"
              >
                <dt>IT 处理措施</dt>
                <dd>{{ formatAdminText(record.reason) }}</dd>
              </div>
            </dl>
          </section>
          <section
            v-if="record.jobId && record.action !== 'validate'"
            aria-label="本次采集记录"
            class="min-w-0 border-t pt-4"
          >
            <div class="mb-4 flex flex-wrap items-center justify-between gap-2">
              <h3 class="m-0 text-sm font-semibold">
                <ChannelFieldLabel
                  label="本次采集记录"
                  help="仅列出本次检查关联的采集批次。有效内容是该批次识别到的内容数，新增和更新是写入结果；多批次间可能重复，不能相加作为渠道热点总数。"
                />
              </h3>
              <span
                v-if="!runsLoading && !runsError"
                class="text-xs text-muted-foreground"
                >共 {{ total }} 批次</span
              >
            </div>
            <div
              v-if="runsError"
              class="mb-3 flex flex-wrap items-center gap-2"
            >
              <p role="alert" class="m-0 text-sm text-red-600">
                {{ runsError }}
              </p>
              <Button size="small" :loading="runsLoading" @click="loadRuns"
                >重新加载采集记录</Button
              >
            </div>
            <Table
              row-key="recordId"
              :columns="columns"
              :data-source="rows"
              :loading="runsLoading"
              :scroll="{ x: 580 }"
              table-layout="fixed"
              size="small"
              :pagination="{
                current: page,
                pageSize,
                total,
                size: 'small',
                showSizeChanger: false,
                hideOnSinglePage: true,
              }"
              @change="changePage"
            >
              <template #bodyCell="{ column, record: run }">
                <Tooltip
                  v-if="column.key === 'startedTime'"
                  title="查看本批次采集内容"
                >
                  <Button
                    type="link"
                    class="h-auto! justify-start! whitespace-normal! p-0! text-left!"
                    :aria-label="`查看 ${formatAdminTime(run.startedTime)} 的采集内容`"
                    @click="emit('run', run as AdminRun)"
                    >{{ formatAdminTime(run.startedTime) }}</Button
                  >
                </Tooltip>
                <span
                  v-else-if="column.key === 'status'"
                  :class="{
                    'text-red-600': ['failed', 'timeout'].includes(run.status),
                    'text-orange-600': run.status === 'partial_failed',
                  }"
                  >{{ labelOf(run.status) }}</span
                >
                <template v-else-if="column.key === 'validCount'">{{
                  run.validCount ?? '-'
                }}</template>
                <div
                  v-else-if="column.key === 'changes'"
                  class="flex flex-wrap gap-x-3"
                >
                  <span>新增 {{ run.insertedCount ?? '-' }}</span>
                  <span>更新 {{ run.updatedCount ?? '-' }}</span>
                </div>
                <Button
                  v-else-if="column.key === 'evidence'"
                  type="link"
                  class="h-auto! p-0!"
                  :loading="
                    evidenceLoading && selectedRun?.recordId === run.recordId
                  "
                  :aria-label="`查看批次 ${run.recordId} 的证据`"
                  @click="loadEvidence(run as AdminRun)"
                  >查看证据</Button
                >
              </template>
              <template #emptyText
                ><Empty
                  :description="
                    runsError
                      ? '采集记录暂不可用'
                      : active
                        ? '正在检查，尚未生成采集记录'
                        : '本次检查没有产生采集记录'
                  "
              /></template>
            </Table>
          </section>
          <details ref="technical" class="min-w-0 border-t pt-4">
            <summary class="cursor-pointer text-sm font-medium">
              技术排查
            </summary>
            <div class="mt-4 min-w-0 space-y-5">
              <dl class="repair-facts">
                <div v-if="missingEnablement" class="sm:col-span-2">
                  <dt>启用结果</dt>
                  <dd>{{ resultNote }}</dd>
                </div>
                <div
                  v-if="formatAdminText(record.message, '') && !passed"
                  class="sm:col-span-2"
                >
                  <dt>本次结果说明</dt>
                  <dd class="max-h-40 overflow-y-auto">
                    {{ formatAdminText(record.message) }}
                  </dd>
                </div>
                <div
                  v-if="
                    formatAdminText(record.reason, '') &&
                    record.action !== 'verify_recovery'
                  "
                  class="sm:col-span-2"
                >
                  <dt>发起说明</dt>
                  <dd>{{ formatAdminText(record.reason) }}</dd>
                </div>
                <div v-if="record.statusCode">
                  <dt>来源响应码</dt>
                  <dd>{{ record.statusCode }}</dd>
                </div>
                <div v-if="formatAdminText(record.errorCode, '')">
                  <dt>错误码</dt>
                  <dd>{{ formatAdminText(record.errorCode) }}</dd>
                </div>
                <div v-if="record.startedTime">
                  <dt>开始时间</dt>
                  <dd>{{ formatAdminTime(record.startedTime) }}</dd>
                </div>
                <div v-if="record.reused">
                  <dt>检查执行</dt>
                  <dd>沿用已有检查，未重复发起</dd>
                </div>
                <div>
                  <dt>检查记录 ID</dt>
                  <dd>{{ record.repairId }}</dd>
                </div>
                <div>
                  <dt>关联执行 ID</dt>
                  <dd>{{ record.jobId || '无关联执行' }}</dd>
                </div>
                <div>
                  <dt>操作人 ID</dt>
                  <dd>{{ record.operatorUserId || '未记录' }}</dd>
                </div>
              </dl>
              <section
                v-if="selectedRun"
                aria-label="选中批次证据"
                class="min-w-0 border-t pt-4"
              >
                <div
                  class="mb-3 flex flex-wrap items-center justify-between gap-2"
                >
                  <h3 class="m-0 text-sm font-semibold">
                    批次 {{ selectedRun.recordId }} 的证据
                  </h3>
                  <Button
                    size="small"
                    :loading="evidenceLoading"
                    @click="loadEvidence(selectedRun)"
                    >重新加载证据</Button
                  >
                </div>
                <p
                  v-if="evidenceError"
                  role="alert"
                  class="text-sm text-red-600"
                >
                  {{ evidenceError }}
                </p>
                <Spin :spinning="evidenceLoading">
                  <dl class="repair-facts">
                    <div>
                      <dt>采集时间</dt>
                      <dd>{{ formatAdminTime(selectedRun.startedTime) }}</dd>
                    </div>
                    <div v-if="formatAdminText(selectedRun.errorCode, '')">
                      <dt>错误码</dt>
                      <dd>{{ formatAdminText(selectedRun.errorCode) }}</dd>
                    </div>
                    <div
                      v-if="runResultNote(selectedRun)"
                      class="sm:col-span-2"
                    >
                      <dt>采集说明</dt>
                      <dd>{{ runResultNote(selectedRun) }}</dd>
                    </div>
                    <template v-if="evidence">
                      <div>
                        <dt>
                          <ChannelFieldLabel
                            label="原始证据"
                            help="这里仅查询证据留存信息，不读取原始响应。保留期内不等于文件已通过可读性校验；摘要仍可用于排查。"
                          />
                        </dt>
                        <dd>
                          {{
                            evidence.available
                              ? '保留期内'
                              : labelOf(
                                  evidence.unavailableReasonCode,
                                  '不可用',
                                )
                          }}
                        </dd>
                      </div>
                      <div>
                        <dt>保留到</dt>
                        <dd>{{ formatAdminTime(evidence.expiresTime) }}</dd>
                      </div>
                    </template>
                  </dl>
                  <pre
                    v-if="
                      formatAdminText(evidence?.diagnosticSummary, '') ||
                      formatAdminText(selectedRun.diagnosticSummary, '')
                    "
                    class="repair-diagnostic mt-3 bg-muted p-3 text-xs"
                    >{{
                      formatAdminText(evidence?.diagnosticSummary, '') ||
                      formatAdminText(selectedRun.diagnosticSummary, '')
                    }}</pre
                  >
                </Spin>
              </section>
              <details class="min-w-0 border-t pt-4">
                <summary class="cursor-pointer text-sm font-medium">
                  当前来源配置（非历史快照）
                </summary>
                <dl class="repair-facts mt-4">
                  <div class="sm:col-span-2">
                    <dt>来源地址</dt>
                    <dd>
                      {{ formatAdminText(config?.sourceUrlSummary, '未加载') }}
                    </dd>
                  </div>
                  <div>
                    <dt>来源配置</dt>
                    <dd>{{ labelOf(channel?.configStatus) }}</dd>
                  </div>
                  <div>
                    <dt>凭据状态</dt>
                    <dd>
                      {{
                        labelOf(
                          config?.credentialStatus ?? channel?.credentialStatus,
                          '未加载',
                        )
                      }}
                    </dd>
                  </div>
                  <div>
                    <dt>适配器</dt>
                    <dd>{{ channel?.adapterCode || '-' }}</dd>
                  </div>
                  <div>
                    <dt>数据读取时间</dt>
                    <dd>{{ formatAdminTime(channel?.asOfTime) }}</dd>
                  </div>
                  <div
                    v-if="formatAdminText(channel?.lastErrorMessage, '')"
                    class="sm:col-span-2"
                  >
                    <dt>最近一次异常</dt>
                    <dd>{{ formatAdminText(channel?.lastErrorMessage) }}</dd>
                  </div>
                </dl>
              </details>
              <div class="space-y-3 border-t pt-4">
                <div class="flex flex-wrap items-center gap-2">
                  <h3 class="m-0 text-sm font-semibold">
                    <ChannelFieldLabel
                      label="交给 IT 排查"
                      help="报告包含本次检查结果、当前页采集摘要、已选批次证据信息和渠道当前情况，不包含全部历史或原始请求响应、凭据。"
                    />
                  </h3>
                  <Tooltip title="复制排查报告"
                    ><Button aria-label="复制排查报告" @click="copyReport"
                      ><Copy :size="15" /></Button
                  ></Tooltip>
                  <Tooltip title="下载排查报告"
                    ><Button aria-label="下载排查报告" @click="downloadReport"
                      ><Download :size="15" /></Button
                  ></Tooltip>
                </div>
                <Space wrap>
                  <Button
                    v-if="canVerify"
                    type="primary"
                    :disabled="actionDisabled || active"
                    @click="emit('verify')"
                    >IT 已处理，验证恢复</Button
                  >
                  <Button
                    :disabled="actionDisabled || active"
                    @click="emit('edit')"
                    >修改来源设置</Button
                  >
                </Space>
              </div>
            </div>
          </details>
        </template>
      </div>
    </Spin>
  </Drawer>
</template>

<style scoped>
.repair-detail {
  overflow-wrap: anywhere;
}

.repair-facts {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px 24px;
  margin-bottom: 0;
}

.repair-facts > div {
  min-width: 0;
}

.repair-facts dt {
  margin-bottom: 4px;
  color: hsl(var(--muted-foreground));
  font-size: 12px;
}

.repair-facts dd {
  margin: 0;
  white-space: pre-wrap;
  font-size: 14px;
  line-height: 22px;
}

.repair-diagnostic {
  max-height: 240px;
  overflow: auto;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

@media (max-width: 639px) {
  .repair-facts {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
