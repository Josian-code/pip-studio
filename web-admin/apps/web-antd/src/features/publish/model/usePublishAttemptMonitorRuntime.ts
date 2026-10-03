import type {
  PublishAttemptMonitor,
  PublishAttemptMonitorQuery,
} from '../api/publish-adapter-admin.api';

import { onBeforeUnmount, onMounted, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';

import { listPublishAttemptMonitor } from '../api/publish-adapter-admin.api';

const PAGE_SIZE = 20;

function errorText(error: unknown) {
  return error instanceof Error ? error.message : '运行监控读取失败，请刷新重试。';
}

/** 后台发布运行监控运行时；只读取脱敏分页结果，不执行恢复或重试。 */
export function usePublishAttemptMonitorRuntime() {
  const route = useRoute();
  const router = useRouter();
  const workspaceId = ref(
    typeof route.query.workspaceId === 'string' ? route.query.workspaceId : '',
  );
  const platformKey = ref(
    typeof route.query.platformKey === 'string' ? route.query.platformKey : '',
  );
  const sceneKey = ref('');
  const adapterKey = ref('');
  const status = ref('');
  const failureCategory = ref('');
  const fromTime = ref('');
  const toTime = ref('');
  const page = ref(1);
  const total = ref(0);
  const records = ref<PublishAttemptMonitor[]>([]);
  const selectedRecord = ref<PublishAttemptMonitor | null>(null);
  const loading = ref(false);
  const error = ref('');
  let requestId = 0;

  async function load(nextPage = page.value) {
    const workspace = workspaceId.value.trim();
    if (!workspace) {
      error.value = '请输入 Workspace ID 后查询。';
      records.value = [];
      total.value = 0;
      return;
    }
    const current = ++requestId;
    loading.value = true;
    error.value = '';
    const query: PublishAttemptMonitorQuery = {
      workspaceId: workspace,
      page: nextPage,
      pageSize: PAGE_SIZE,
    };
    if (platformKey.value.trim()) query.platformKey = platformKey.value.trim();
    if (sceneKey.value.trim()) query.sceneKey = sceneKey.value.trim();
    if (adapterKey.value.trim()) query.adapterKey = adapterKey.value.trim();
    if (status.value) query.status = status.value;
    if (failureCategory.value) query.failureCategory = failureCategory.value;
    if (fromTime.value) query.fromTime = fromTime.value;
    if (toTime.value) query.toTime = toTime.value;
    try {
      const result = await listPublishAttemptMonitor(query);
      if (current !== requestId) return;
      records.value = result.records;
      selectedRecord.value =
        selectedRecord.value &&
        result.records.some((item) => item.attemptId === selectedRecord.value?.attemptId)
          ? result.records.find((item) => item.attemptId === selectedRecord.value?.attemptId) || null
          : result.records[0] || null;
      total.value = result.totalCount;
      page.value = nextPage;
    } catch (cause) {
      if (current !== requestId) return;
      records.value = [];
      selectedRecord.value = null;
      total.value = 0;
      error.value = errorText(cause);
    } finally {
      if (current === requestId) loading.value = false;
    }
  }

  function search() {
    void load(1);
  }

  function selectRecord(record: PublishAttemptMonitor) {
    selectedRecord.value = record;
  }

  function statusLabel(value: null | string) {
    return (
      {
        running: '执行中',
        succeeded: '已完成',
        failed: '失败',
        unknown: '结果未知',
        cancelled: '已取消',
      }[value || ''] || value || '未知'
    );
  }

  function statusColor(value: null | string) {
    if (value === 'succeeded') return 'green';
    if (value === 'failed' || value === 'unknown') return 'red';
    if (value === 'running') return 'blue';
    return 'default';
  }

  function failureLabel(value: null | string) {
    return (
      {
        prepareBlocked: '准备阻断',
        uploadFailed: '上传失败',
        submitRejected: '提交拒绝',
        authorizationExpired: '授权失效',
        providerReviewRejected: '平台审核拒绝',
        handoffUnconfirmed: '接力未确认',
      }[value || ''] || value || '无'
    );
  }

  function openAttempt(record: PublishAttemptMonitor) {
    if (!record.sceneKey || !record.ruleBundleId || !record.ruleHash) return;
    void router.push({
      name: 'SocialPlatformScene',
      params: { sceneKey: record.sceneKey },
      query: {
        workspaceId: record.workspaceId,
        attemptId: record.attemptId,
        ruleBundleId: record.ruleBundleId,
        monitorStatus: record.status || undefined,
      },
    });
  }

  onMounted(() => {
    // Workspace ID 由管理员明确输入，初始化时不隐式读取或选择租户。
  });

  onBeforeUnmount(() => {
    requestId++;
  });

  return {
    workspaceId,
    platformKey,
    sceneKey,
    adapterKey,
    status,
    failureCategory,
    fromTime,
    toTime,
    page,
    total,
    records,
    selectedRecord,
    loading,
    error,
    load,
    search,
    statusLabel,
    statusColor,
    failureLabel,
    openAttempt,
    selectRecord,
  };
}
