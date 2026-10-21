import type { PublishAccountAdminTarget, PublishAccountRecord } from '../api/publish-account-admin.api';
import type { MaybeRefOrGetter } from 'vue';

import { onBeforeUnmount, ref, toValue, watch } from 'vue';

import { listAdminAccountPublishAttempts, listAdminAccountPublishRecords } from '../api/publish-account-admin.api';
import { ADMIN_ACCOUNT_PUBLISH_PAGE_SIZE } from '../config/publish-account-admin.constant';

/** 账号详情中的两类物理分页；切换目标/类型、关闭与卸载均清理旧页并取消迟到响应。 */
export function useAccountPublishAdminRuntime(
  target: MaybeRefOrGetter<PublishAccountAdminTarget | null>,
) {
  const mode = ref<'attempts' | 'records'>('records');
  const page = ref(1);
  const total = ref<number | null>(null);
  const records = ref<PublishAccountRecord[]>([]);
  const loading = ref(false);
  const error = ref('');
  let requestId = 0;
  let controller: AbortController | undefined;
  let requestedPage = 1;

  async function load(nextPage = page.value) {
    const selected = toValue(target);
    const current = ++requestId;
    controller?.abort();
    records.value = [];
    total.value = null;
    error.value = '';
    loading.value = false;
    requestedPage = nextPage;
    if (!selected) return;
    if (!/^[1-9]\d*$/.test(selected.workspaceId) || !/^[1-9]\d*$/.test(selected.accountId) ||
        !Number.isSafeInteger(nextPage) || nextPage < 1) {
      error.value = '账号发布查询需要明确的工作空间、账号和有效页码。';
      return;
    }
    // 复制调用时目标，避免依赖可变列表对象或全局默认工作空间。
    const query = {
      workspaceId: selected.workspaceId, accountId: selected.accountId,
      page: nextPage, size: ADMIN_ACCOUNT_PUBLISH_PAGE_SIZE,
    };
    const queryMode = mode.value;
    controller = new AbortController();
    loading.value = true;
    try {
      const result = await (queryMode === 'records'
        ? listAdminAccountPublishRecords(query, controller.signal)
        : listAdminAccountPublishAttempts(query, controller.signal));
      if (current !== requestId) return;
      if (result.records.some((row) => row.workspaceId !== query.workspaceId ||
          row.accountId !== query.accountId))
        throw new Error('发布记录与当前账号不一致，请重新读取。');
      records.value = result.records;
      total.value = result.totalCount;
      page.value = nextPage;
    } catch (cause) {
      if (current === requestId)
        error.value = cause instanceof Error ? cause.message : '发布记录读取失败，请重试。';
    } finally {
      if (current === requestId) loading.value = false;
    }
  }

  function retry() {
    return load(requestedPage);
  }

  watch(
    () => {
      const selected = toValue(target);
      return [selected?.workspaceId, selected?.accountId, mode.value] as const;
    },
    () => {
      page.value = 1;
      void load(1);
    },
    { immediate: true, flush: 'sync' },
  );
  onBeforeUnmount(() => {
    requestId++;
    controller?.abort();
    records.value = [];
    total.value = null;
    loading.value = false;
    error.value = '';
  });
  return { mode, page, total, records, loading, error, load, retry };
}
