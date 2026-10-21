import { describe, expect, it } from 'vitest';
import { accountProfileDraft } from './account-preferences-form';
import type { AdminAccountProfileSnapshot } from '../api/account-admin-detail.types';

describe('account profile draft', () => {
  it('preserves legacy production intent without modifying the original snapshot', () => {
    const snapshot: AdminAccountProfileSnapshot = {
      workspaceId: '1',
      accountId: '2',
      identityVersion: 1,
      profileVersion: 1,
      schemaVersion: 2,
      source: 'legacy',
      profile: {
        positioning: '',
        domain: '',
        topics: [],
        audience: '',
        languageTag: '',
        writingPersona: '',
        writingStyle: '',
        visualStyle: '',
        constraints: null,
        mediaPreferences: {
          image: { aspectRatio: '3:4', imageCount: 6, composition: '居中' },
          code: { languages: ['Java'] },
        },
      },
    };
    const draft = accountProfileDraft(snapshot);
    expect(draft.contentDefaults.image).toEqual({
      canvas: { mode: 'ratio', ratioWidth: 3, ratioHeight: 4 },
      imageCount: 6,
    });
    expect(draft.mediaPreferences.image).toEqual({ composition: '居中' });
    expect(draft.mediaPreferences.code?.languages).toEqual(['Java']);
    expect(snapshot.profile?.mediaPreferences?.image?.imageCount).toBe(6);
    expect(snapshot.profile?.contentDefaults).toBeUndefined();
  });
});
