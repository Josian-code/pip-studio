import type {
  PlatformConnectionConfig,
  PlatformConnectionField,
  PlatformConnectionMethod,
} from '../api/social-platform.api';

import {
  PLATFORM_CONNECTION_FIELD_KEY,
  PLATFORM_CONNECTION_LIMITS,
  PLATFORM_CONNECTION_METHOD_OPTIONS,
  PLATFORM_CONNECTION_STRATEGY_KEY,
  PLATFORM_CONNECTION_TEXT_LENGTH,
} from '../config/platform-connection.constant';

/** 复制允许的参数描述字段，丢弃任何不属于元数据契约的值。 */
export function copyPlatformConnectionConfig(
  config?: null | PlatformConnectionConfig,
): PlatformConnectionConfig {
  return {
    schemaVersion: config?.schemaVersion || 1,
    methods: (config?.methods || []).map((method) => ({
      key: method.key,
      type: method.type,
      displayName: method.displayName,
      description: method.description || null,
      strategyKey: method.strategyKey || null,
      ...(method.guide ? { guide: { steps: [...method.guide.steps], helpUrl: method.guide.helpUrl || null } } : {}),
      ...(config?.schemaVersion === 2 ? {
        authProtocol: method.authProtocol ?? null,
        interaction: method.interaction ?? null,
        executionModes: method.executionModes ? [...method.executionModes] : null,
      } : {}),
      fields: method.fields.map((field) => ({
        key: field.key,
        label: field.label,
        ...(field.placeholder ? { placeholder: field.placeholder } : {}),
        ...(field.helpText ? { helpText: field.helpText } : {}),
        inputType: field.inputType,
        required: field.required,
        secret: field.secret,
        maxLength: field.maxLength,
        ...(config?.schemaVersion === 2 ? { valueOwner: field.valueOwner ?? null } : {}),
        ...(field.inputType === 'select'
          ? {
              options: (field.options || []).map((option) => ({
                value: option.value,
                label: option.label,
              })),
            }
          : {}),
      })),
    })),
  };
}

/** 提供常用连接方式的参数起点，管理员仍需按实际平台文档维护。 */
export function createPlatformConnectionMethod(
  type: PlatformConnectionMethod['type'],
): PlatformConnectionMethod {
  const fields: PlatformConnectionField[] = [];
  if (type === 'appCredentials') {
    fields.push({
      key: 'externalAccountId',
      label: '应用 ID / AppKey',
      inputType: 'text',
      required: true,
      secret: false,
      maxLength: PLATFORM_CONNECTION_TEXT_LENGTH,
    });
  }
  if (type === 'token' || type === 'appCredentials') {
    fields.push({
      key: 'secret',
      label: type === 'token' ? 'Token / API Key' : '应用 Secret',
      inputType: 'password',
      required: true,
      secret: true,
      maxLength: PLATFORM_CONNECTION_LIMITS.fieldValue,
    });
  }
  return {
    key: type,
    type,
    displayName:
      PLATFORM_CONNECTION_METHOD_OPTIONS.find((option) => option.value === type)
        ?.label || type,
    description: null,
    strategyKey: null,
    fields,
  };
}

/** 元数据表单的即时错误；后端仍进行完整可信校验。 */
export function validatePlatformConnectionConfig(
  config: PlatformConnectionConfig,
): string {
  if (config.methods.length > PLATFORM_CONNECTION_LIMITS.methods)
    return '每个平台最多配置 8 种连接方式。';
  const methodKeys = new Set<string>();
  for (const [index, method] of config.methods.entries()) {
    const prefix = `连接方式 ${index + 1}`;
    if (!PLATFORM_CONNECTION_FIELD_KEY.test(method.key))
      return `${prefix}的标识需以字母开头，仅使用字母、数字、下划线，最多 64 字符。`;
    if (methodKeys.has(method.key)) return `${prefix}的标识重复。`;
    methodKeys.add(method.key);
    if (!method.displayName.trim() ||
        method.displayName.length > PLATFORM_CONNECTION_LIMITS.label)
      return `${prefix}的名称必填且最多 128 字符。`;
    if ((method.description?.length || 0) > PLATFORM_CONNECTION_LIMITS.description)
      return `${prefix}的说明最多 1000 字符。`;
    if (method.guide && (method.guide.steps.length > 8 || method.guide.steps.some((step) => !step.trim() || step.length > 300)))
      return `${prefix}的操作步骤最多 8 条，每条 1–300 字符。`;
    if (method.guide?.helpUrl && (method.guide.helpUrl.length > 2048 || !connectionHelpUrl(method.guide.helpUrl)))
      return `${prefix}的帮助链接需为不含账号密码的 HTTP 或 HTTPS 地址。`;
    if (method.strategyKey && !PLATFORM_CONNECTION_STRATEGY_KEY.test(method.strategyKey))
      return `${prefix}的策略键格式不正确。`;
    if (config.schemaVersion === 2 && (!method.authProtocol || !method.interaction ||
        !method.executionModes?.length || method.executionModes.length > 4 ||
        new Set(method.executionModes).size !== method.executionModes.length))
      return `${prefix}需明确授权协议、登录交互和 1–4 个不同的允许执行方式。`;
    if (method.fields.length > PLATFORM_CONNECTION_LIMITS.fields)
      return `${prefix}最多配置 16 个参数。`;
    const fieldKeys = new Set<string>();
    for (const [fieldIndex, field] of method.fields.entries()) {
      const fieldPrefix = `${prefix}的参数 ${fieldIndex + 1}`;
      if (!PLATFORM_CONNECTION_FIELD_KEY.test(field.key))
        return `${fieldPrefix}的标识格式不正确。`;
      if (fieldKeys.has(field.key)) return `${fieldPrefix}的标识重复。`;
      fieldKeys.add(field.key);
      if ((field.placeholder?.length || 0) > 200 || (field.helpText?.length || 0) > 500)
        return `${fieldPrefix}的输入提示最多 200 字符，获取说明最多 500 字符。`;
      if (!field.label.trim() || field.label.length > PLATFORM_CONNECTION_LIMITS.label)
        return `${fieldPrefix}的名称必填且最多 128 字符。`;
      if (!Number.isInteger(field.maxLength) || field.maxLength < 1 ||
          field.maxLength > PLATFORM_CONNECTION_LIMITS.fieldValue)
        return `${fieldPrefix}的长度限制需为 1–4096 的整数。`;
      if ((field.inputType === 'password') !== field.secret)
        return `${fieldPrefix}的秘密参数必须使用秘密输入。`;
      if (config.schemaVersion === 2 && !['account', 'systemApplication'].includes(field.valueOwner || ''))
        return `${fieldPrefix}需明确由账号还是系统应用维护。`;
      if (/token|secret|password|passwd|apikey|authorization|cookie/i.test(
        field.key.replaceAll('_', ''),
      ) && !field.secret)
        return `${fieldPrefix}属于秘密参数，请选择秘密输入。`;
      if (field.key === 'externalAccountId' && (field.secret || field.maxLength > 255))
        return `${fieldPrefix}的外部账号标识应为普通参数，长度最多 255。`;
      if (field.inputType !== 'select') continue;
      const options = field.options || [];
      if (!options.length || options.length > PLATFORM_CONNECTION_LIMITS.options)
        return `${fieldPrefix}需提供 1–50 个枚举选项。`;
      const optionValues = new Set<string>();
      for (const option of options) {
        if (!option.value.trim() || option.value.length > PLATFORM_CONNECTION_LIMITS.optionValue ||
            !option.label.trim() || option.label.length > PLATFORM_CONNECTION_LIMITS.label)
          return `${fieldPrefix}的选项值/名称必填，分别最多 255/128 字符。`;
        if (optionValues.has(option.value)) return `${fieldPrefix}的选项值重复。`;
        optionValues.add(option.value);
      }
    }
  }
  return '';
}

/** 明确采用格式2的编辑起点；保存前管理员仍需核对真实协议与执行条件。 */
export function upgradePlatformConnectionConfig(config: PlatformConnectionConfig): PlatformConnectionConfig {
  return {
    schemaVersion: 2,
    methods: config.methods.map((method) => ({
      ...method,
      authProtocol: method.type === 'token' ? 'apiKey' : method.type === 'appCredentials' ? 'appCredentials'
        : method.type === 'oauth' ? 'oauth2' : ['qrcode', 'localSession'].includes(method.type) ? 'browserSession' : 'none',
      interaction: method.type === 'oauth' ? 'redirect' : method.type === 'qrcode' ? 'qrcode'
        : method.type === 'localSession' ? 'interactiveLogin' : method.type === 'none' ? 'none' : 'form',
      executionModes: ['qrcode', 'localSession'].includes(method.type) ? ['localWorker'] : ['serverApi'],
      fields: method.fields.map((field) => ({ ...field, valueOwner: 'account' })),
    })),
  };
}

/** 指引链接只用于跳转，不作为授权地址或服务器请求目标。 */
export function connectionHelpUrl(value?: string | null): string {
  try {
    const url = new URL(value || '');
    return ['http:', 'https:'].includes(url.protocol) && !url.username && !url.password ? url.href : '';
  } catch { return ''; }
}
