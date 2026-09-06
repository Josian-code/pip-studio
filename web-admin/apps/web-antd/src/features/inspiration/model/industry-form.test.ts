import { describe, expect, it } from 'vitest';
import { industryDraft, industryFormError, industryPayload } from './industry-form';
import type { AdminIndustry } from '../api';

const row: AdminIndustry = {
  industryId: '1234567890123456789',
  version: 3,
  name: '科技',
  description: '',
  enabled: true,
  visible: true,
  fallback: false,
  sortOrder: 1,
  matchPriority: 100,
  keywords: ['ai'],
  excludedKeywords: [],
  ambiguousKeywords: [],
};
describe('industry forms', () => {
  it('keeps an independent complete draft with an exact identity and no reason', () => {
    const draft = industryDraft(row);
    draft.keywords.push(' OpenAI ', 'AI');
    expect(row.keywords).toEqual(['ai']);
    expect(industryPayload(draft)).toEqual({
      industryId: row.industryId,
      expectedVersion: 3,
      name: '科技',
      description: '',
      enabled: true,
      visible: true,
      sortOrder: 1,
      matchPriority: 100,
      keywords: ['ai', 'openai'],
      excludedKeywords: [],
      ambiguousKeywords: [],
    });
  });
  it('allows clearing a dictionary and rejects ambiguous or conflicting rules', () => {
    const draft = industryDraft(row);
    draft.keywords = [];
    expect(industryFormError(draft)).toBe('');
    draft.ambiguousKeywords = ['ai'];
    expect(industryFormError(draft)).toContain('歧义词');
    draft.keywords = ['ai'];
    draft.excludedKeywords = ['AI'];
    expect(industryFormError(draft)).toContain('不能相同');
  });
});
