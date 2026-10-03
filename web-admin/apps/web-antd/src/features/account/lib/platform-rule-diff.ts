import type {
  PlatformConfigJsonValue,
  PlatformRuleSpec,
} from '../api/social-platform.api';

export interface PlatformRuleChange {
  category: '字段' | '接入' | '媒体' | '样式';
  description: string;
  review: boolean;
}

type Media = PlatformRuleSpec['mediaRules'][number];
type JsonObject = { [key: string]: PlatformConfigJsonValue };

function object(value: PlatformConfigJsonValue | undefined): JsonObject {
  return value && typeof value === 'object' && !Array.isArray(value)
    ? value
    : {};
}

function normalized(value: unknown): string {
  if (value === undefined) return 'undefined';
  if (Array.isArray(value))
    return `[${value.map((item) => normalized(item)).join(',')}]`;
  if (value && typeof value === 'object')
    return `{${Object.entries(value)
      .toSorted(([a], [b]) => a.localeCompare(b))
      .map(([key, item]) => `${JSON.stringify(key)}:${normalized(item)}`)
      .join(',')}}`;
  return JSON.stringify(value);
}

function setChanged(before: string[], after: string[]) {
  return normalized(before.toSorted()) !== normalized(after.toSorted());
}

function display(value: unknown) {
  return value === null || value === undefined || value === ''
    ? '未设置'
    : String(value);
}

/** 仅比较已读取的两个规则结构；不是数据库影响统计或运行时资格判断。 */
export function diffPlatformRule(
  before: PlatformRuleSpec,
  after: PlatformRuleSpec,
): PlatformRuleChange[] {
  const changes: PlatformRuleChange[] = [];
  const add = (
    category: PlatformRuleChange['category'],
    description: string,
    review = false,
  ) => changes.push({ category, description, review });
  const scalar = (
    category: PlatformRuleChange['category'],
    label: string,
    previous: unknown,
    current: unknown,
    review = false,
  ) => {
    if (previous !== current)
      add(
        category,
        `${label}：${display(previous)} → ${display(current)}`,
        review,
      );
  };

  scalar('接入', '连接器', before.adapterKey, after.adapterKey, true);
  scalar(
    '接入',
    '连接器最低版本',
    before.minAdapterVersion,
    after.minAdapterVersion,
    true,
  );
  scalar(
    '接入',
    '连接器最高版本',
    before.maxAdapterVersion,
    after.maxAdapterVersion,
    true,
  );
  scalar(
    '接入',
    '连接策略',
    before.connectionStrategyKey,
    after.connectionStrategyKey,
    true,
  );
  if (setChanged(before.requiredScopes, after.requiredScopes))
    add(
      '接入',
      `授权 Scope：${before.requiredScopes.join('、') || '无'} → ${after.requiredScopes.join('、') || '无'}`,
      true,
    );
  scalar('样式', '样式策略', before.stylePolicyKey, after.stylePolicyKey, true);
  scalar(
    '样式',
    '样式版本',
    before.stylePolicyVersion,
    after.stylePolicyVersion,
    true,
  );

  const oldFields = new Map(before.fields.map((item) => [item.key, item]));
  const newFields = new Map(after.fields.map((item) => [item.key, item]));
  const oldSchema = object(before.fieldsSchema);
  const newSchema = object(after.fieldsSchema);
  const oldProperties = object(oldSchema.properties);
  const newProperties = object(newSchema.properties);
  const required = (schema: JsonObject) =>
    Array.isArray(schema.required)
      ? schema.required.filter(
          (item): item is string => typeof item === 'string',
        )
      : [];
  const oldRequired = required(oldSchema);
  const newRequired = required(newSchema);
  for (const key of new Set([...oldFields.keys(), ...newFields.keys()])) {
    const previous = oldFields.get(key);
    const current = newFields.get(key);
    if (!previous || !current) {
      add('字段', `${key}：${previous ? '移除' : '新增'}`, true);
      continue;
    }
    const label = `${key}（${current.label}）`;
    scalar('字段', `${label} 显示名称`, previous.label, current.label);
    scalar('字段', `${label} 默认来源`, previous.source, current.source, true);
    scalar(
      '字段',
      `${label} 用户确认`,
      previous.userConfirmationRequired ? '需要' : '不需要',
      current.userConfirmationRequired ? '需要' : '不需要',
      true,
    );
    scalar(
      '字段',
      `${label} 根级必填`,
      oldRequired.includes(key) ? '是' : '否',
      newRequired.includes(key) ? '是' : '否',
      true,
    );
    const oldProperty = object(oldProperties[key]);
    const newProperty = object(newProperties[key]);
    scalar('字段', `${label} 类型`, oldProperty.type, newProperty.type, true);
    scalar(
      '字段',
      `${label} 最大长度（字符）`,
      oldProperty.maxLength,
      newProperty.maxLength,
      true,
    );
    if (normalized(oldProperty.enum) !== normalized(newProperty.enum))
      add('字段', `${label} 可选值变更`, true);
    const remaining = (property: JsonObject) => {
      const { type: _type, maxLength: _max, enum: _enum, ...rest } = property;
      return rest;
    };
    if (
      normalized(remaining(oldProperty)) !== normalized(remaining(newProperty))
    )
      add('字段', `${label} 其他 Schema 约束变更，需查看高级 JSON`, true);
  }
  const remainingSchema = (schema: JsonObject) => {
    const { required: _required, properties: _properties, ...rest } = schema;
    return rest;
  };
  if (
    normalized(remainingSchema(oldSchema)) !==
      normalized(remainingSchema(newSchema)) ||
    normalized(oldRequired.filter((key) => !oldFields.has(key)).toSorted()) !==
      normalized(newRequired.filter((key) => !newFields.has(key)).toSorted()) ||
    normalized(
      Object.fromEntries(
        Object.entries(oldProperties).filter(([key]) => !oldFields.has(key)),
      ),
    ) !==
      normalized(
        Object.fromEntries(
          Object.entries(newProperties).filter(([key]) => !newFields.has(key)),
        ),
      )
  )
    add('字段', '顶层条件或未列出字段的 Schema 变更，需查看高级 JSON', true);

  const oldMedia = new Map(before.mediaRules.map((item) => [item.role, item]));
  const newMedia = new Map(after.mediaRules.map((item) => [item.role, item]));
  const limits: {
    key: Exclude<keyof Media, 'mimeTypes' | 'role'>;
    label: string;
  }[] = [
    { key: 'minCount', label: '最少数量' },
    { key: 'maxCount', label: '最多数量' },
    { key: 'maxBytes', label: '单文件字节上限' },
    { key: 'minWidthPx', label: '最小宽（像素）' },
    { key: 'maxWidthPx', label: '最大宽（像素）' },
    { key: 'minHeightPx', label: '最小高（像素）' },
    { key: 'maxHeightPx', label: '最大高（像素）' },
  ];
  for (const role of new Set([...oldMedia.keys(), ...newMedia.keys()])) {
    const previous = oldMedia.get(role);
    const current = newMedia.get(role);
    if (!previous || !current) {
      add('媒体', `${role}：${previous ? '移除' : '新增'}角色`, true);
      continue;
    }
    if (setChanged(previous.mimeTypes, current.mimeTypes))
      add(
        '媒体',
        `${role} MIME：${previous.mimeTypes.join('、') || '无'} → ${current.mimeTypes.join('、') || '无'}`,
        true,
      );
    for (const limit of limits)
      scalar(
        '媒体',
        `${role} ${limit.label}`,
        previous[limit.key],
        current[limit.key],
        true,
      );
  }
  return changes;
}
