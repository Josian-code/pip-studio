import type {
  AdminConfigField,
  AdminProfile,
  AdminConfigSavePayload,
} from '../api';

export type ConfigValue = boolean | number | null | (number | null)[];
export type ConfigDraft = Record<string, ConfigValue>;

export function displayConfigValue(value: unknown): string {
  return Array.isArray(value)
    ? value.join(' / ')
    : typeof value === 'boolean'
      ? value
        ? '开启'
        : '关闭'
      : typeof value === 'number'
        ? String(value)
        : '未记录';
}

/** 从服务端完整对象读取已声明的字段，不解析或展示任意 JSON。 */
export function configValue(
  values: Record<string, unknown>,
  path: string,
): ConfigValue {
  let value: unknown = values;
  for (const key of path.split('.')) {
    value =
      value && typeof value === 'object'
        ? (value as Record<string, unknown>)[key]
        : null;
  }
  return Array.isArray(value) ? [...value] : (value as ConfigValue);
}

/** 创建独立编辑副本；恢复默认也只修改此副本。 */
export function configDraft(
  profile: AdminProfile,
  defaults = false,
): ConfigDraft {
  return Object.fromEntries(
    profile.fields.map((field) => [
      field.path,
      defaults
        ? Array.isArray(field.defaultValue)
          ? [...field.defaultValue]
          : field.defaultValue
        : configValue(profile.values, field.path),
    ]),
  );
}

/** 保留输入类型并检查范围和自愈顺序，后端仍做最终校验。 */
export function configFieldError(
  field: AdminConfigField,
  value: ConfigValue | undefined,
): string {
  const integer = (item: unknown) =>
    typeof item === 'number' &&
    Number.isSafeInteger(item) &&
    item >= field.min &&
    item <= field.max;
  if (field.type === 'boolean')
    return typeof value === 'boolean' ? '' : '请选择开关状态';
  if (field.type === 'integer')
    return integer(value) ? '' : `请输入 ${field.min} 至 ${field.max} 的整数`;
  if (
    !Array.isArray(value) ||
    !value.length ||
    value.length > 8 ||
    !value.every(integer)
  ) {
    return `请设置 1 至 8 次重试，每次 ${field.min} 至 ${field.max} 秒`;
  }
  return value.some(
    (entry, index) => index > 0 && Number(entry) < Number(value[index - 1]),
  )
    ? '后一次重试间隔不能短于前一次'
    : '';
}

/** 把当前分组字段组装成完整保存请求，标识与内容始终来自同一次编辑。 */
export function configPayload(
  profile: AdminProfile,
  draft: ConfigDraft,
): AdminConfigSavePayload {
  const values: Record<string, unknown> = {};
  for (const field of profile.fields) {
    const keys = field.path.split('.');
    let target = values;
    for (const key of keys.slice(0, -1)) {
      target[key] ??= {};
      target = target[key] as Record<string, unknown>;
    }
    target[keys[keys.length - 1]!] = draft[field.path];
  }
  return {
    configType: profile.configType,
    expectedProfileId: profile.profileId,
    values,
  };
}
