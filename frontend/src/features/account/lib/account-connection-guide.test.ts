import { describe, expect, it } from 'vitest';
import { accountConnectionGuide, accountConnectionHelpUrl, accountConnectionMethodLabel } from './account-connection-guide';
import type { AccountConnectionMethod } from '../api/account-connection-parameters.api';
const method: AccountConnectionMethod = { key: 'oauth', type: 'oauth', displayName: 'OAuth 对接参数（待接入）', description: '', connectionSupported: false, fields: [] };
describe('account connection guidance', () => {
  it('uses short historic names and keeps administrator custom names', () => {
    expect(accountConnectionMethodLabel(method)).toBe('前往平台授权');
    expect(accountConnectionMethodLabel({ ...method, displayName: '连接企业账号' })).toBe('连接企业账号');
  });
  it('uses configured instructions and preserves an explicitly empty guide', () => {
    const guide = { steps: ['访问账号设置'], helpUrl: 'https://example.com/help' };
    expect(accountConnectionGuide({ ...method, guide })).toEqual(guide);
    expect(accountConnectionGuide({ ...method, guide: { steps: [] } }).steps).toEqual([]);
    expect(accountConnectionGuide(method).steps[0]).toContain('接入完成后');
    expect(method.connectionSupported).toBe(false);
  });
  it('never renders executable or credential-bearing help links', () => {
    for (const url of ['javascript:alert(1)', 'data:text/html,test', '/relative', 'https://user:pass@example.com/']) expect(accountConnectionHelpUrl(url)).toBe('');
    expect(accountConnectionHelpUrl('https://example.com/help')).toBe('https://example.com/help');
  });
});
