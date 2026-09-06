import { describe, expect, it } from 'vitest';
import {
  adminTrendBucketEnd,
  authModeOptions,
  formatAdminReason,
  formatAdminText,
  formatAdminRawHeat,
  formatAdminTime,
  formatCount,
  labelOf,
  parseAdminTime,
  runResultNote,
} from './labels';

describe('inspiration admin time labels', () => {
  it('distinguishes unavailable raw heat placeholders from observed zero', () => {
    expect(formatAdminRawHeat('unavailable', 0)).toBe('来源未提供');
    expect(formatAdminRawHeat('not_available', 0)).toBe('来源未提供');
    expect(formatAdminRawHeat(undefined, undefined)).toBe('来源未提供');
    expect(formatAdminRawHeat('0', 0)).toBe('0');
    expect(formatAdminRawHeat('', 128)).toBe('128');
    expect(formatAdminRawHeat('1.2万阅读', 12000)).toBe('1.2万阅读');
  });
  it('treats backend LocalDateTime values as UTC', () => {
    expect(parseAdminTime('2026-08-04T03:28:26')?.toISOString()).toBe(
      '2026-08-04T03:28:26.000Z',
    );
  });

  it('preserves explicit offsets', () => {
    expect(parseAdminTime('2026-08-04T11:28:26+08:00')?.toISOString()).toBe(
      '2026-08-04T03:28:26.000Z',
    );
  });

  it('labels trend points by the end of their aggregation bucket', () => {
    expect(
      adminTrendBucketEnd('2026-08-04T01:28:26', '24h')?.toISOString(),
    ).toBe('2026-08-04T01:58:26.000Z');
    expect(
      adminTrendBucketEnd('2026-08-03T03:28:26', '7d')?.toISOString(),
    ).toBe('2026-08-03T09:28:26.000Z');
  });
});

describe('operator-facing inspiration values', () => {
  it('labels the four channel collection types without guessing missing values', () => {
    expect(
      ['rss', 'html', 'json', 'adapter', null].map((value) =>
        labelOf(value, '未记录'),
      ),
    ).toEqual(['RSS', 'HTML', 'JSON', 'Adapter', '未记录']);
  });

  it.each([
    null,
    undefined,
    '',
    ' none ',
    'NONE',
    'unknown',
    'undefined',
    'undefind',
    'null',
    'NaN',
  ])(
    'does not expose missing system values or turn them into zero: %j',
    (value) => {
      expect(formatAdminText(value)).toBe('未提供');
      expect(formatAdminText(value, '')).toBe('');
      expect(formatAdminTime(value)).toBe('未记录');
      expect(formatCount(value)).toBe('未知');
      expect(labelOf(value, '未确认授权')).toBe('未确认授权');
    },
  );

  it('keeps real zeroes, negative changes, descriptions and diagnostic codes', () => {
    expect(formatAdminText(0)).toBe('0');
    expect(formatCount(0)).toBe('0');
    expect(formatCount(-1.5)).toBe('-1.5');
    expect(formatCount(Infinity)).toBe('未知');
    expect(formatCount('not-a-number')).toBe('未知');
    expect(formatAdminText('HTTP_TIMEOUT')).toBe('HTTP_TIMEOUT');
    expect(formatAdminText('关于 undefined 的说明')).toBe(
      '关于 undefined 的说明',
    );
    expect(formatAdminTime('not-a-date')).toBe('未记录');
  });

  it('translates enums without confusing no error, no content and authentication', () => {
    expect(labelOf('none', '未提供正文')).toBe('未提供正文');
    expect(authModeOptions.find((entry) => entry.value === 'none')?.label).toBe(
      '无需认证',
    );
    expect(labelOf('new_internal_state', '暂不可用')).toBe('暂不可用');
    expect(labelOf('toString')).toBe('未知');
    expect(labelOf('suppressed')).toBe('暂不展示');
    expect(labelOf('unavailable')).toBe('暂不可用');
    expect(labelOf('burst')).toBe('快速上升');
    expect(labelOf('已启用')).toBe('已启用');
    expect(
      [
        'set_catalog_visible',
        'set_followable',
        'pause_collect',
        'resume_collect',
        'change_platform',
        'change_capability',
      ].map((action) => labelOf(action)),
    ).toEqual([
      '调整目录展示',
      '调整订阅与收藏',
      '暂停自动采集',
      '恢复自动采集',
      '调整所属平台',
      '调整渠道用途',
    ]);
    expect(formatAdminReason('channel_rank_fallback')).toBe('根据来源排名估算');
  });

  it('skips sentinel messages before using the actual collection reason', () => {
    expect(runResultNote({ errorMessage: 'none', statusReason: 'none' })).toBe(
      '',
    );
    expect(
      runResultNote({ errorMessage: 'none', statusReason: 'fetch_failed' }),
    ).toBe('来源获取失败');
    expect(
      runResultNote({
        errorMessage: '来源拒绝访问',
        statusReason: 'fetch_failed',
      }),
    ).toBe('来源拒绝访问');
    expect(
      runResultNote({ statusReason: 'new_internal_reason' }, '未提供具体说明'),
    ).toBe('未提供具体说明');
  });
});
