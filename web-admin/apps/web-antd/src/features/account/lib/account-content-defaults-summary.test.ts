import { describe, expect, it } from 'vitest';

import { accountContentDefaultSections, accountDefaultValue } from './account-content-defaults-summary';

describe('account default sources', () => {
  it('inherits platform canvas while preserving an account count', () => {
    const sections = accountContentDefaultSections(
      { image: { imageCount: 5 } },
      { image: { imageCount: 3, canvas: { mode: 'ratio', ratioWidth: 16, ratioHeight: 9 } } },
    );
    expect(sections.find((section) => section.title === '图片')?.lines).toEqual([
      { label: '画布', value: '16:9', source: '平台建议' },
      { label: '生成张数', value: '5', source: '账号自定义' },
    ]);
  });
  it('replaces the whole canvas rather than joining pixels and ratio fields', () => {
    const image = accountContentDefaultSections(
      { image: { canvas: { mode: 'pixels', widthPx: 1024, heightPx: 1024 } } },
      { image: { canvas: { mode: 'ratio', ratioWidth: 16, ratioHeight: 9 } } },
    ).find((section) => section.title === '图片');
    expect(image?.lines[0]).toEqual({ label: '画布', value: '1024 × 1024 像素', source: '账号自定义' });
  });
  it('preserves false and does not invent a system default', () => {
    expect(accountDefaultValue(false, true)).toEqual({ value: false, source: '账号自定义' });
    expect(accountDefaultValue(undefined, undefined)).toEqual({
      value: undefined, source: '暂无建议，由本次创作决定',
    });
  });
});
