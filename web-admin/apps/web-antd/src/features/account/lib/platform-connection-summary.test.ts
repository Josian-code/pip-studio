import { describe, expect, it } from 'vitest';
import { platformConnectionLabels } from './platform-connection-summary';
import { createPlatformConnectionMethod } from './platform-connection-config';
describe('platform connection list summary', () => {
  it('uses short distinct method labels without deployment prose', () => {
    const oauth = { ...createPlatformConnectionMethod('oauth'), displayName: 'OAuth 对接参数（待接入）' };
    expect(platformConnectionLabels({ schemaVersion: 1, methods: [oauth, oauth, createPlatformConnectionMethod('qrcode')] })).toEqual(['OAuth', '扫码']);
    expect(platformConnectionLabels(null)).toEqual([]);
  });
});
