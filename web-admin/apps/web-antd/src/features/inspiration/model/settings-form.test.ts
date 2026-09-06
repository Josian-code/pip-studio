import { describe, expect, it } from 'vitest';
import type { AdminProfile } from '../api';
import { configDraft, configFieldError, configPayload } from './settings-form';

export const profile: AdminProfile = {
  profileId: '1234567890123456789',
  configType: 'collection',
  title: '采集与自愈',
  fields: [
    {
      path: 'scheduledEnabled',
      group: '采集',
      label: '自动采集',
      type: 'boolean',
      defaultValue: true,
      min: 0,
      max: 0,
    },
    {
      path: 'channelRecovery.retryDelaysSeconds',
      group: '自愈',
      label: '重试间隔',
      type: 'integerList',
      defaultValue: [60, 300],
      min: 1,
      max: 86400,
    },
  ],
  values: {
    scheduledEnabled: false,
    channelRecovery: { retryDelaysSeconds: [120, 600] },
  },
};

describe('current policy editor', () => {
  it('isolates current values, defaults and save tokens without precision loss', () => {
    const draft = configDraft(profile);
    (draft['channelRecovery.retryDelaysSeconds'] as number[]).push(900);
    expect(profile.values.channelRecovery).toEqual({
      retryDelaysSeconds: [120, 600],
    });
    const defaults = configDraft(profile, true);
    (defaults['channelRecovery.retryDelaysSeconds'] as number[]).push(1000);
    expect(profile.fields[1]!.defaultValue).toEqual([60, 300]);
    expect(configPayload(profile, draft)).toEqual({
      configType: 'collection',
      expectedProfileId: profile.profileId,
      values: {
        scheduledEnabled: false,
        channelRecovery: { retryDelaysSeconds: [120, 600, 900] },
      },
    });
  });

  it('rejects blank, unordered, too many and non-integral retry values', () => {
    const field = profile.fields[1]!;
    for (const value of [
      null,
      [],
      [null],
      [100, 60],
      [1.5],
      Array(9).fill(60),
      [86401],
    ]) {
      expect(configFieldError(field, value)).not.toBe('');
    }
    expect(configFieldError(field, [60, 60, 300])).toBe('');
    expect(configFieldError(profile.fields[0]!, null)).not.toBe('');
  });
});
