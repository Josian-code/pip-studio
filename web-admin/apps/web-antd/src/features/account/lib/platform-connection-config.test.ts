import { describe, expect, it } from 'vitest';

import {
  copyPlatformConnectionConfig,
  createPlatformConnectionMethod,
  validatePlatformConnectionConfig,
  upgradePlatformConnectionConfig,
} from './platform-connection-config';

describe('platform connection metadata', () => {
  it('copies only the metadata contract and never serializes a credential value', () => {
    const method = createPlatformConnectionMethod('token');
    Object.assign(method.fields[0]!, {
      value: 'transient secret',
      defaultValue: 'transient secret',
      editorId: 'temporary',
    });
    const copied = copyPlatformConnectionConfig({ schemaVersion: 1, methods: [method] });
    expect(copied.methods[0]?.fields[0]).toEqual({
      key: 'secret',
      label: 'Token / API Key',
      inputType: 'password',
      required: true,
      secret: true,
      maxLength: 4096,
    });
    expect(JSON.stringify(copied)).not.toContain('transient');
    copied.methods[0]!.displayName = 'Changed';
    expect(method.displayName).not.toBe('Changed');
  });

  it('allows a connector declaration without pretending it is installed', () => {
    const method = createPlatformConnectionMethod('qrcode');
    method.strategyKey = 'unimplemented.connector';
    expect(validatePlatformConnectionConfig({ schemaVersion: 1, methods: [method] })).toBe('');
    expect(method.fields).toEqual([]);
  });

  it('rejects duplicate identities and public parameters that should be secret', () => {
    const method = createPlatformConnectionMethod('appCredentials');
    const config = { schemaVersion: 1 as const, methods: [method] };
    method.fields.push({
      key: 'access_token',
      label: 'Token',
      inputType: 'text',
      required: true,
      secret: false,
      maxLength: 255,
    });
    expect(validatePlatformConnectionConfig(config)).toContain('秘密参数');
    method.fields.pop();
    config.methods.push(createPlatformConnectionMethod('appCredentials'));
    expect(validatePlatformConnectionConfig(config)).toContain('标识重复');
  });

  it('requires bounded enum options and ordinary external account identity', () => {
    const method = createPlatformConnectionMethod('appCredentials');
    const config = { schemaVersion: 1 as const, methods: [method] };
    method.fields[0]!.maxLength = 4096;
    expect(validatePlatformConnectionConfig(config)).toContain('外部账号标识');
    method.fields[0]!.maxLength = 255;
    method.fields.push({
      key: 'region',
      label: '区域',
      inputType: 'select',
      required: true,
      secret: false,
      maxLength: 255,
      options: [],
    });
    expect(validatePlatformConnectionConfig(config)).toContain('枚举选项');
  });

  it('preserves explicit format 2 ownership and protocol metadata without any parameter value', () => {
    const config = upgradePlatformConnectionConfig({
      schemaVersion: 1, methods: [createPlatformConnectionMethod('appCredentials')],
    });
    config.methods[0]!.fields[0]!.valueOwner = 'systemApplication';
    Object.assign(config.methods[0]!.fields[0]!, { value: 'must not serialize' });
    const copied = copyPlatformConnectionConfig(config);
    expect(copied.schemaVersion).toBe(2);
    expect(copied.methods[0]).toMatchObject({
      authProtocol: 'appCredentials', interaction: 'form', executionModes: ['serverApi'],
      fields: [expect.objectContaining({ valueOwner: 'systemApplication' }), expect.objectContaining({ valueOwner: 'account' })],
    });
    expect(JSON.stringify(copied)).not.toContain('must not serialize');
    expect(validatePlatformConnectionConfig(copied)).toBe('');
    copied.methods[0]!.executionModes = ['serverApi', 'serverApi'];
    expect(validatePlatformConnectionConfig(copied)).toContain('不同');
  });
  it('preserves editable guides and rejects unsafe links without reclassifying parameters', () => {
    const method = createPlatformConnectionMethod('token');
    method.guide = { steps: ['打开设置', '复制访问密钥'], helpUrl: 'https://example.com/help' };
    method.fields[0]!.helpText = '账号设置中的访问密钥';
    method.fields[0]!.placeholder = '粘贴访问密钥';
    const config = { schemaVersion: 1 as const, methods: [method] };
    const copied = copyPlatformConnectionConfig(config);
    expect(copied.methods[0]?.guide).toEqual(method.guide);
    expect(copied.methods[0]?.fields[0]).toMatchObject({ secret: true, helpText: '账号设置中的访问密钥', placeholder: '粘贴访问密钥' });
    copied.methods[0]!.guide!.steps.push('保存');
    expect(method.guide.steps).toHaveLength(2);
    expect(validatePlatformConnectionConfig(config)).toBe('');
    for (const link of ['javascript:alert(1)', 'data:text/html,test', '/relative', 'https://user:pass@example.com/']) {
      method.guide.helpUrl = link;
      expect(validatePlatformConnectionConfig(config)).toContain('帮助链接');
    }
  });

});
