import type { AdminAccountConnectionParameters } from '../api/account-admin-detail.types';

/** 定义变化后按实际采用快照解释旧值；快照缺失时不按新字段猜测旧值含义。 */
export function accountConnectionParameterMethod(
  parameters: AdminAccountConnectionParameters | null,
) {
  if (!parameters) return undefined;
  if (parameters.definitionChanged) {
    return parameters.adoptedMethod?.key === parameters.selectedMethodKey
      ? parameters.adoptedMethod : undefined;
  }
  return parameters.methods.find((item) => item.key === parameters.selectedMethodKey);
}

/** 只投影可信定义的参数；秘密字段即使错误地出现在 values 中也不会展示。 */
export function accountConnectionParameterLines(
  parameters: AdminAccountConnectionParameters | null,
) {
  const method = accountConnectionParameterMethod(parameters);
  if (!parameters || !method) return [];
  return method.fields.map((field) => {
    const secret = field.secret || field.inputType === 'password';
    const value = field.valueOwner === 'systemApplication' ? '由后台系统应用维护' : secret
      ? parameters.secretConfigured[field.key] ? '已保存' : '未配置'
      : parameters.values[field.key] || '未配置';
    return {
      key: field.key,
      label: field.label,
      secret,
      value: !secret && field.inputType === 'select'
        ? field.options?.find((option) => option.value === value)?.label || value
        : value,
    };
  });
}
