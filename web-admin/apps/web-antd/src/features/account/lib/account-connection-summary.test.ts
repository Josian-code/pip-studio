import type { AdminAccountConnectionParameters } from '../api/account-admin-detail.types';

import { describe, expect, it } from 'vitest';

import {
  accountConnectionParameterLines,
  accountConnectionParameterMethod,
} from './account-connection-summary';

function parameters(): AdminAccountConnectionParameters {
  return {
    workspaceId: '11', accountId: '9007199254740993', accountVersion: '8',
    identityVersion: 1, authVersion: 2, credentialVersion: '6', platformVersion: '5',
    selectedMethodKey: 'token', methods: [{
      key: 'token', type: 'token', displayName: '接口 Token', connectionSupported: false,
      fields: [
        { key: 'secret', label: 'Token', inputType: 'password', required: true, secret: true, maxLength: 4096 },
        { key: 'passwordFallback', label: '旧秘密', inputType: 'password', required: false, secret: false, maxLength: 100 },
        { key: 'area', label: '区域', inputType: 'select', required: false, secret: false, maxLength: 50,
          options: [{ value: 'cn', label: '中国' }] },
      ],
    }],
    values: { secret: 'never-render-this-token', passwordFallback: 'never-render-this-password',
      area: 'cn', undeclared: 'never-render-undeclared-value' },
    secretConfigured: { secret: true },
  };
}

describe('read-only account connection parameters', () => {
  it('shows presence flags for secrets even if an unexpected response contains their values', () => {
    const result = accountConnectionParameterLines(parameters());
    expect(result).toEqual([
      { key: 'secret', label: 'Token', secret: true, value: '已保存' },
      { key: 'passwordFallback', label: '旧秘密', secret: true, value: '未配置' },
      { key: 'area', label: '区域', secret: false, value: '中国' },
    ]);
    expect(JSON.stringify(result)).not.toContain('never-render');
  });

  it('does not guess a selected method or expose undeclared parameter values', () => {
    const value = parameters();
    value.selectedMethodKey = 'removed-method';
    expect(accountConnectionParameterLines(value)).toEqual([]);
    expect(accountConnectionParameterLines(null)).toEqual([]);
  });

  it('uses the adopted definition when current labels or field semantics change', () => {
    const value = parameters();
    value.definitionChanged = true;
    value.adoptedMethod = structuredClone(value.methods[0]!);
    value.methods[0]!.fields = [{
      key: 'area', label: '新区域秘密', inputType: 'password',
      required: true, secret: true, maxLength: 4096,
    }];
    expect(accountConnectionParameterMethod(value)).toEqual(value.adoptedMethod);
    expect(accountConnectionParameterLines(value)).toContainEqual({
      key: 'area', label: '区域', secret: false, value: '中国',
    });
  });

  it('does not expose an adopted secret when the current definition makes its field ordinary', () => {
    const value = parameters();
    value.definitionChanged = true;
    value.adoptedMethod = structuredClone(value.methods[0]!);
    value.methods[0]!.fields = [{
      key: 'secret', label: '新的普通字段', inputType: 'text',
      required: false, secret: false, maxLength: 4096,
    }];
    expect(accountConnectionParameterLines(value)[0]).toEqual({
      key: 'secret', label: 'Token', secret: true, value: '已保存',
    });
    expect(JSON.stringify(accountConnectionParameterLines(value))).not.toContain('never-render');
  });

  it('can show saved parameters for a removed method only from its actual adopted snapshot', () => {
    const value = parameters();
    value.definitionChanged = true;
    value.adoptedMethod = structuredClone(value.methods[0]!);
    value.methods = [];
    expect(accountConnectionParameterLines(value)).toHaveLength(3);
    value.adoptedMethod = null;
    expect(accountConnectionParameterLines(value)).toEqual([]);
  });

  it('does not reinterpret legacy values when adoption is unknown or points to a different method', () => {
    const value = parameters();
    value.definitionChanged = true;
    expect(accountConnectionParameterLines(value)).toEqual([]);
    value.adoptedMethod = { ...value.methods[0]!, key: 'another-method' };
    expect(accountConnectionParameterLines(value)).toEqual([]);
  });
});
