import { createApp, h, nextTick, reactive } from 'vue';
import { afterEach, describe, expect, it, vi } from 'vitest';
import type {
  AdminChannel,
  AdminChannelRepair,
} from '#/features/inspiration/api';
import {
  cancelAdminExecutionTask,
  getAdminChannelRepair,
  getAdminRunEvidence,
  listAdminChannelRepairs,
  listAdminRuns,
} from '#/features/inspiration/api';
import { repairResultNote } from '#/features/inspiration/model/channel-presentation';
import ChannelRepairDetail from './channel-repair-detail.vue';

vi.mock('#/features/inspiration/api', () => ({
  listAdminRuns: vi.fn(),
  getAdminRunEvidence: vi.fn(),
  getAdminChannelRepair: vi.fn(),
  listAdminChannelRepairs: vi.fn(),
  cancelAdminExecutionTask: vi.fn(),
}));
let app: ReturnType<typeof createApp> | undefined;
afterEach(() => {
  app?.unmount();
  document.body.innerHTML = '';
  vi.clearAllMocks();
});

describe('channel repair history detail', () => {
  it('uses the selected historical record, isolates batch paging and rejects late responses', async () => {
    const repair = (id: number): AdminChannelRepair => ({
      repairId: id,
      channelId: 10,
      jobId: id + 30,
      action: 'recover',
      status: 'failed',
    });
    vi.mocked(getAdminChannelRepair).mockImplementation(async (_, id) =>
      repair(id),
    );
    const props = reactive({
      open: false,
      channel: { channelId: 10, channelName: '渠道' } as AdminChannel,
      config: null,
      repairId: 10,
      jobId: null,
      canVerify: false,
      actionDisabled: false,
    });
    const root = document.createElement('div');
    document.body.append(root);
    app = createApp({ render: () => h(ChannelRepairDetail, props) });
    app.mount(root);
    await nextTick();
    expect(getAdminChannelRepair).not.toHaveBeenCalled();
    let resolveOld!: (value: Awaited<ReturnType<typeof listAdminRuns>>) => void;
    vi.mocked(listAdminRuns).mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          resolveOld = resolve;
        }),
    );
    props.open = true;
    await vi.waitFor(() =>
      expect(listAdminRuns).toHaveBeenCalledWith({
        channelId: 10,
        jobId: 40,
        limit: 10,
        offset: 0,
      }),
    );
    vi.mocked(listAdminRuns).mockResolvedValueOnce({
      records: [
        {
          recordId: 52,
          status: 'succeeded',
          statusReason: '选中检查的采集记录',
        },
      ],
      totalCount: 1,
    });
    props.repairId = 11;
    await vi.waitFor(() =>
      expect(
        document.querySelector('[aria-label="查看批次 52 的证据"]'),
      ).not.toBeNull(),
    );
    resolveOld({
      records: [{ recordId: 51, statusReason: '过期采集记录' }],
      totalCount: 1,
    });
    await nextTick();
    expect(document.body.textContent).not.toContain('过期采集记录');
    expect(listAdminRuns).toHaveBeenLastCalledWith({
      channelId: 10,
      jobId: 41,
      limit: 10,
      offset: 0,
    });
    expect(getAdminRunEvidence).not.toHaveBeenCalled();
    vi.mocked(getAdminRunEvidence).mockRejectedValueOnce(
      new Error('evidence unavailable'),
    );
    const evidenceButton = document.querySelector<HTMLButtonElement>(
      '[aria-label="查看批次 52 的证据"]',
    )!;
    evidenceButton.click();
    await vi.waitFor(() =>
      expect(document.body.textContent).toContain('本批次证据加载失败'),
    );
    expect(getAdminRunEvidence).toHaveBeenCalledWith(52);
    expect(document.body.textContent).toContain('选中检查的采集记录');
    vi.mocked(listAdminRuns).mockRejectedValueOnce(new Error('network'));
    props.repairId = 12;
    await vi.waitFor(() =>
      expect(document.body.textContent).toContain('本次采集记录加载失败'),
    );
    expect(document.body.textContent).not.toContain('本批次证据加载失败');
    vi.mocked(getAdminChannelRepair).mockResolvedValueOnce({
      ...repair(13),
      action: 'validate',
      jobId: null,
    });
    props.repairId = 13;
    await vi.waitFor(() =>
      expect(document.body.textContent).not.toContain('本次采集记录加载失败'),
    );
    expect(document.body.textContent).not.toContain('过期采集记录');
    expect(listAdminChannelRepairs).not.toHaveBeenCalled();
    expect(document.body.textContent).toContain('技术排查');
    expect(document.body.textContent).not.toContain('任务');
  });

  it.each([
    [{ status: 'queued' }, ''],
    [{ status: 'running' }, ''],
    [{ status: 'completed' }, ''],
    [{ status: 'succeeded' }, ''],
    [{ status: 'running', cancelRequested: true }, '已申请取消，等待确认。'],
    [
      { status: 'completed', action: 'validate', validationItemCount: 0 },
      '解析到 0 条内容。仅验证来源，未采集入库或变更启停设置。',
    ],
    [
      { status: 'completed', action: 'validate' },
      '仅验证来源，未采集入库或变更启停设置。',
    ],
    [
      { status: 'completed', action: 'validate_enable' },
      '执行记录未提供启用结果。',
    ],
    [
      { status: 'completed', action: 'validate_enable', enabled: null },
      '执行记录未提供启用结果。',
    ],
    [
      { status: 'completed', action: 'validate_enable', enabled: false },
      '本次未执行启用。',
    ],
    [
      { status: 'completed', action: 'validate_enable', enabled: true },
      '已执行启用。',
    ],
    [{ status: 'failed', jobId: null }, '检查未能开始，未产生验证结果。'],
    [{ status: 'failed', jobId: 42 }, ''],
    [{ status: 'canceled' }, ''],
    [{ status: 'unavailable' }, '仅保留发起记录。'],
    [{ status: 'timeout' }, ''],
    [{ status: 'unknown' }, ''],
  ])(
    'does not infer a business outcome from acceptance or current health: %j',
    (fields, expected) => {
      expect(
        repairResultNote({
          repairId: 1,
          channelId: 10,
          jobId: 42,
          action: 'recover',
          ...fields,
        } as AdminChannelRepair),
      ).toBe(expected);
    },
  );

  it('shows one result and keeps missing enablement only in folded technical details and the report', async () => {
    const record: AdminChannelRepair = {
      repairId: 1,
      channelId: 10,
      jobId: 42,
      action: 'check',
      status: 'completed',
      message: '本次采集检查通过',
      errorCode: 'none',
    };
    vi.mocked(getAdminChannelRepair).mockResolvedValue(record);
    vi.mocked(listAdminRuns).mockResolvedValue({
      records: [
        {
          recordId: 101,
          status: 'succeeded',
          validCount: 0,
          insertedCount: 0,
          updatedCount: 0,
          errorCode: 'none',
          errorMessage: 'undefined',
          statusReason: 'none',
        },
      ],
      totalCount: 1,
    });
    const copy = vi.fn().mockResolvedValue(undefined);
    Object.defineProperty(navigator, 'clipboard', {
      configurable: true,
      value: { writeText: copy },
    });
    const props = reactive({
      open: true,
      channel: {
        channelId: 10,
        channelName: 'Livid',
        lifecycleStatus: 'active',
        recoveryStatus: 'healthy',
      } as AdminChannel,
      config: null,
      repairId: 1,
      jobId: null,
      canVerify: false,
      actionDisabled: false,
    });
    const root = document.createElement('div');
    document.body.append(root);
    app = createApp({ render: () => h(ChannelRepairDetail, props) });
    app.mount(root);
    await vi.waitFor(() =>
      expect(
        document.querySelector('[aria-label="查看批次 101 的证据"]'),
      ).not.toBeNull(),
    );
    const detail = document.querySelector('.repair-detail')!;
    expect(detail.querySelectorAll('.ant-tag')).toHaveLength(1);
    expect(detail.textContent?.match(/检查通过/g)).toHaveLength(1);
    expect(detail.textContent).not.toMatch(
      /本次结论|当前渠道|正常|本次采集检查通过/,
    );
    expect(detail.querySelector('[aria-label="检查信息"] p')).toBeNull();
    expect(detail.textContent).toContain('新增 0');
    expect(detail.textContent).toContain('更新 0');
    expect(detail.querySelector('details')?.open).toBe(false);
    vi.mocked(getAdminRunEvidence).mockResolvedValueOnce({
      recordId: 101,
      available: false,
      unavailableReasonCode: 'unknown',
    });
    detail
      .querySelector<HTMLButtonElement>('[aria-label="查看批次 101 的证据"]')!
      .click();
    await vi.waitFor(() =>
      expect(getAdminRunEvidence).toHaveBeenCalledWith(101),
    );
    await nextTick();
    expect(detail.textContent).not.toMatch(/\b(?:none|undefined|unknown)\b/);
    const evidenceDetails = detail.querySelector(
      '[aria-label="选中批次证据"]',
    )!;
    expect(evidenceDetails.textContent).not.toContain('错误码');
    expect(evidenceDetails.textContent).not.toContain('采集说明');
    vi.mocked(getAdminChannelRepair).mockResolvedValue({
      ...record,
      repairId: 2,
      action: 'validate_enable',
    });
    props.repairId = 2;
    await vi.waitFor(() =>
      expect(detail.querySelector('details')?.textContent).toContain(
        '执行记录未提供启用结果。',
      ),
    );
    expect(detail.textContent?.match(/检查通过/g)).toHaveLength(1);
    expect(detail.querySelector('[aria-label="检查信息"] p')).toBeNull();
    expect(detail.querySelector('details')?.open).toBe(false);
    expect(detail.textContent).not.toContain('已执行启用');
    expect(detail.textContent).not.toContain('历史记录未保存启用结果');
    expect(detail.textContent).not.toContain('不能据此认定');
    detail
      .querySelector<HTMLButtonElement>('[aria-label="复制排查报告"]')!
      .click();
    await vi.waitFor(() => expect(copy).toHaveBeenCalled());
    expect(copy.mock.calls[0]![0]).toContain('执行记录未提供启用结果。');
  });

  it('keeps historical failure separate from current health, reports only loaded evidence, and clears late evidence', async () => {
    const props = reactive({
      open: true,
      channel: {
        channelId: 10,
        channelName: '已恢复渠道',
        entryType: 'executable_channel',
        lifecycleStatus: 'active',
        complianceStatus: 'allowed',
        configStatus: 'ready',
        recoveryStatus: 'healthy',
        lastRunStatus: 'succeeded',
        lastSuccessTime: '2026-09-06T00:00:00',
      } as AdminChannel,
      config: null,
      repairId: 1,
      jobId: null,
      canVerify: false,
      actionDisabled: false,
    });
    vi.mocked(getAdminChannelRepair).mockImplementation(async (_, id) => ({
      repairId: id,
      channelId: 10,
      jobId: 42,
      action: 'recover',
      status: 'failed',
      errorCode: 'HTTP_TIMEOUT',
      message: '来源连接超时',
    }));
    vi.mocked(listAdminRuns).mockResolvedValue({
      records: [
        {
          recordId: 101,
          status: 'failed',
          validCount: 0,
          diagnosticSummary: '已脱敏摘要',
        },
      ],
      totalCount: 21,
    });
    const copy = vi.fn().mockResolvedValue(undefined);
    Object.defineProperty(navigator, 'clipboard', {
      configurable: true,
      value: { writeText: copy },
    });
    const root = document.createElement('div');
    document.body.append(root);
    app = createApp({ render: () => h(ChannelRepairDetail, props) });
    app.mount(root);
    await vi.waitFor(() =>
      expect(
        document.querySelector('[aria-label="查看批次 101 的证据"]'),
      ).not.toBeNull(),
    );
    const conclusion = document.querySelector('[aria-label="检查结果"]')!;
    expect(conclusion.textContent).toContain('检查未通过');
    expect(conclusion.textContent).not.toContain('正常');
    expect(document.body.textContent).not.toContain('当前渠道');
    expect(conclusion.textContent).not.toContain('请联系 IT');
    expect(document.querySelector('details')?.open).toBe(false);
    document
      .querySelector<HTMLButtonElement>('[aria-label="复制排查报告"]')!
      .click();
    await vi.waitFor(() => expect(copy).toHaveBeenCalled());
    expect(copy.mock.calls[0]![0]).toContain('仅含第 1 页 1 条，共 21 条');
    expect(copy.mock.calls[0]![0]).toContain(
      '渠道当前状态（不是历史配置快照）',
    );
    expect(copy.mock.calls[0]![0]).toContain('证据读取：未加载');
    expect(copy.mock.calls[0]![0]).toContain('HTTP_TIMEOUT');
    expect(document.body.textContent).toContain('HTTP_TIMEOUT');
    expect(document.body.textContent).toContain('来源连接超时');
    let resolveEvidence!: (
      value: Awaited<ReturnType<typeof getAdminRunEvidence>>,
    ) => void;
    vi.mocked(getAdminRunEvidence).mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          resolveEvidence = resolve;
        }),
    );
    document
      .querySelector<HTMLButtonElement>('[aria-label="查看批次 101 的证据"]')!
      .click();
    await vi.waitFor(() =>
      expect(getAdminRunEvidence).toHaveBeenCalledWith(101),
    );
    expect(document.querySelector('details')?.open).toBe(true);
    props.repairId = 2;
    await nextTick();
    resolveEvidence({
      recordId: 101,
      diagnosticSummary: '上一条检查的迟到证据',
    });
    await nextTick();
    expect(document.body.textContent).not.toContain('上一条检查的迟到证据');
    expect(document.querySelector('[aria-label="选中批次证据"]')).toBeNull();
    expect(document.querySelector('details')?.open).toBe(false);
    const detailReads = vi.mocked(getAdminChannelRepair).mock.calls.length;
    props.channel = { ...props.channel, lastRunStatus: 'failed' };
    await nextTick();
    expect(getAdminChannelRepair).toHaveBeenCalledTimes(detailReads);
    expect(document.querySelector('[aria-label="检查结果"]')?.textContent).toBe(
      '检查未通过',
    );
    document.querySelector<HTMLElement>('.ant-pagination-item-2')!.click();
    await vi.waitFor(() =>
      expect(listAdminRuns).toHaveBeenLastCalledWith({
        channelId: 10,
        jobId: 42,
        limit: 10,
        offset: 10,
      }),
    );
    expect(getAdminChannelRepair).toHaveBeenCalledTimes(detailReads);
  });

  it('shows the conclusion before batches finish, and prevents repeated cancellation', async () => {
    vi.mocked(getAdminChannelRepair).mockResolvedValue({
      repairId: 1,
      channelId: 10,
      jobId: 42,
      action: 'check',
      status: 'running',
    });
    let resolveRuns!: (
      value: Awaited<ReturnType<typeof listAdminRuns>>,
    ) => void;
    vi.mocked(listAdminRuns).mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          resolveRuns = resolve;
        }),
    );
    const root = document.createElement('div');
    document.body.append(root);
    app = createApp({
      render: () =>
        h(ChannelRepairDetail, {
          open: true,
          channel: { channelId: 10 } as AdminChannel,
          repairId: 1,
          jobId: null,
          config: null,
          canVerify: false,
          actionDisabled: false,
        }),
    });
    app.mount(root);
    await vi.waitFor(() =>
      expect(
        document.querySelector('[aria-label="检查结果"]')?.textContent,
      ).toBe('检查中'),
    );
    expect(document.querySelector('[aria-label="检查信息"]')).not.toBeNull();
    vi.mocked(getAdminChannelRepair).mockResolvedValueOnce({
      repairId: 1,
      channelId: 10,
      jobId: 42,
      action: 'check',
      status: 'running',
      cancelRequested: true,
    });
    vi.mocked(cancelAdminExecutionTask).mockResolvedValueOnce({ ok: true });
    [...document.querySelectorAll('button')]
      .find((button) => button.textContent?.includes('取消检查'))!
      .click();
    await vi.waitFor(() =>
      expect(document.body.textContent).toContain('已申请取消，等待确认。'),
    );
    expect(cancelAdminExecutionTask).toHaveBeenCalledTimes(1);
    expect(
      [...document.querySelectorAll('button')].find((button) =>
        button.textContent?.includes('取消中'),
      )?.disabled,
    ).toBe(true);
    resolveRuns({ records: [], totalCount: 0 });
    await nextTick();
  });
});
