import { describe, expect, it } from 'vitest';
import type { AdminChannel, AdminRun } from '../api';
import {
  channelOperationState,
  channelOperationReason,
  channelOperationStates,
  channelRecoveryReport,
  channelSchedule,
  diagnoseChannel,
} from './channel-diagnosis';
import {
  channelConditionOptions,
  channelConditionQuery,
} from './runtime/useAdminChannelListRuntime';

const channel = {
  entryType: 'executable_channel',
  lifecycleStatus: 'active',
  complianceStatus: 'allowed',
  configStatus: 'ready',
  collectPolicy: 'always',
  lastRunStatus: 'succeeded',
  updateTime: '2026-09-05T06:00:00',
} as AdminChannel;

describe('operator channel diagnosis', () => {
  it.each([
    [{}, 'normal'],
    [{ entryType: 'route_template', lifecycleStatus: 'paused' }, 'normal'],
    [{ lifecycleStatus: 'paused', recoveryStatus: 'pending_it' }, 'paused'],
    [{ lifecycleStatus: 'disabled' }, 'disabled'],
    [{ lifecycleStatus: 'restricted' }, 'abnormal'],
    [{ lifecycleStatus: 'candidate' }, 'candidate'],
    [{ complianceStatus: 'review', configStatus: 'invalid' }, 'abnormal'],
    [{ configStatus: 'incomplete', recoveryStatus: 'pending_it' }, 'abnormal'],
    [{ credentialStatus: 'missing' }, 'abnormal'],
    [{ recoveryStatus: 'self_healing' }, 'abnormal'],
    [{ recoveryStatus: 'repairing' }, 'abnormal'],
    [{ recoveryStatus: 'observing' }, 'normal'],
    [{ recoveryStatus: 'observing', lastRunStatus: 'failed' }, 'abnormal'],
    [{ recoveryStatus: 'pending_operator' }, 'abnormal'],
    [{ manualRequired: true }, 'abnormal'],
    [
      {
        manualRequired: true,
        lifecycleStatus: 'restricted',
        recoveryStatus: 'pending_it',
        configStatus: 'invalid',
      },
      'abnormal',
    ],
    [{ lastRunStatus: 'failed' }, 'abnormal'],
    [{ lastRunStatus: 'partial_failed' }, 'abnormal'],
    [{ lastSuccessTime: undefined }, 'normal'],
    [{ recoveryStatus: undefined }, 'normal'],
    [{ collectPolicy: 'on_follow', subscriptionCount: 0 }, 'normal'],
    [{ collectPolicy: 'manual' }, 'normal'],
    [
      {
        lifecycleStatus: 'paused',
        manualRequired: true,
        recoveryStatus: 'pending_it',
      },
      'paused',
    ],
    [
      {
        entryType: 'route_template',
        lifecycleStatus: 'paused',
        configStatus: 'invalid',
      },
      'abnormal',
    ],
    [{ lifecycleStatus: 'disabled', manualRequired: true }, 'disabled'],
  ] as const)(
    'matches the visible filter and state priority for %j',
    (changes, value) => {
      const state = channelOperationState({
        ...channel,
        recoveryStatus: 'healthy',
        lastSuccessTime: '2026-09-06T00:00:00',
        ...changes,
      });
      expect(state.value).toBe(value);
      expect(channelConditionOptions).toContainEqual({
        value,
        label: state.label,
      });
      expect(channelConditionQuery(value)).toEqual({
        issueStatus: `display_${value}`,
      });
    },
  );
  it('offers every displayed primary state exactly once', () => {
    expect(channelConditionOptions.map(({ value }) => value)).toEqual([
      'normal',
      'abnormal',
      'paused',
      'disabled',
      'candidate',
    ]);
    expect(channelConditionOptions).toEqual(
      channelOperationStates.map(({ value, label }) => ({ value, label })),
    );
    expect(
      new Set(channelConditionOptions.map(({ value }) => value)).size,
    ).toBe(channelConditionOptions.length);
  });
  it('prioritizes operational stops over a historical healthy state without inventing a next execution', () => {
    expect(
      channelOperationState({
        ...channel,
        lifecycleStatus: 'paused',
        recoveryStatus: 'healthy',
      }).label,
    ).toBe('已暂停');
    expect(
      channelOperationState({ ...channel, recoveryStatus: 'pending_it' }).label,
    ).toBe('异常');
    expect(
      channelOperationReason({ ...channel, recoveryStatus: 'pending_it' }),
    ).toContain('IT');
    expect(
      channelOperationState({
        ...channel,
        configStatus: 'incomplete',
        recoveryStatus: 'healthy',
      }).label,
    ).toBe('异常');
    expect(
      channelOperationState({ ...channel, recoveryStatus: 'healthy' }).label,
    ).toBe('正常');
    expect(channelSchedule({ ...channel, collectPolicy: 'manual' })).toBe(
      '仅手动采集',
    );
    expect(
      channelSchedule({
        ...channel,
        collectPolicy: 'on_follow',
        subscriptionCount: 0,
        collectable: false,
      }),
    ).toBe('等待用户订阅');
    expect(channelSchedule({ ...channel, lifecycleStatus: 'paused' })).toBe(
      '自动采集已停止',
    );
    expect(channelSchedule({ ...channel, collectable: true })).toBe('');
  });
  it.each([
    [{ lifecycleStatus: 'paused' }, '运营暂停', 'validate_enable'],
    [
      { lifecycleStatus: 'paused', manualRequired: true },
      '运营暂停',
      'validate_enable',
    ],
    [
      {
        entryType: 'route_template',
        lifecycleStatus: 'paused',
        manualRequired: true,
      },
      '参数模板，不直接采集',
      null,
    ],
    [{ complianceStatus: 'blocked' }, '合规状态限制服务', 'validate_enable'],
    [{ lifecycleStatus: 'disabled' }, '渠道已停用', 'validate_enable'],
    [{ configStatus: 'incomplete' }, '来源配置未就绪', 'edit'],
    [{ lifecycleStatus: 'candidate' }, '渠道尚未上线', 'validate_enable'],
    [{ recoveryStatus: 'self_healing' }, '正在自动自愈', null],
    [
      { recoveryStatus: 'repairing', manualRequired: true },
      '正在修复渠道',
      null,
    ],
    [
      { recoveryStatus: 'pending_it', manualRequired: true },
      '需要 IT 检查',
      'verify_recovery',
    ],
    [{ recoveryStatus: 'observing' }, '已恢复，观察中', null],
    [
      { recoveryStatus: 'observing', collectPolicy: 'manual' },
      '已恢复，观察中',
      'recover_check',
    ],
    [
      { lifecycleStatus: 'restricted', manualRequired: true },
      '自动重试已转人工处理',
      'recover',
    ],
    [
      { lastRunStatus: 'failed', lastErrorCode: '14004' },
      '来源内容格式已变化',
      'validate',
    ],
  ] as const)('uses explicit governance state %j', (changes, title, action) => {
    expect(diagnoseChannel({ ...channel, ...changes })).toMatchObject({
      title,
      action,
    });
  });

  it.each([401, 403, 404, 410, 429, 503])(
    'uses structured HTTP evidence: %s',
    (statusCode) => {
      const result = diagnoseChannel(channel, undefined, {
        validationStatus: 'failed',
        statusCode,
        validatedAt: '2026-09-05T07:00:00Z',
      });
      expect(result.action).toBe('validate');
      expect(result.title).not.toBe('采集未通过');
    },
  );

  it('exports incident and impact without copying private source configuration', () => {
    const report = channelRecoveryReport({
      ...channel,
      channelId: 71,
      channelName: '测试渠道',
      recoveryStatus: 'pending_it',
      recoveryIncidentId: 'incident-71',
      subscriptionCount: 12,
      subscriptionWorkspaceCount: 4,
      sourceUrlSummary: 'https://example.com/?token=must-not-export',
    });
    expect(report).toContain('incident-71');
    expect(report).toContain('12 个有效订阅 / 4 个工作区');
    expect(report).not.toContain('must-not-export');
  });

  it('ignores earlier validation after a newer collection or config change', () => {
    expect(
      diagnoseChannel(channel, undefined, {
        validationStatus: 'failed',
        statusCode: 403,
        validatedAt: '2026-09-05T05:00:00Z',
      }).action,
    ).toBe('validate');
    expect(
      diagnoseChannel(channel, { diagnosticSummary: 'null' } as AdminRun)
        .action,
    ).toBe('validate');
  });
});
