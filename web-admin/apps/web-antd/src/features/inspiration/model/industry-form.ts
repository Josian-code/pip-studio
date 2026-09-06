import type { AdminIndustry, AdminIndustrySavePayload } from '../api';

/** 独立编辑草稿，取消不改变当前目录。 */
export function industryDraft(row: AdminIndustry | null): AdminIndustrySavePayload {
  return row
    ? {
        industryId: row.industryId,
        expectedVersion: row.version,
        name: row.name,
        description: row.description,
        enabled: row.enabled,
        visible: row.visible,
        sortOrder: row.sortOrder,
        matchPriority: row.matchPriority,
        keywords: [...row.keywords],
        excludedKeywords: [...row.excludedKeywords],
        ambiguousKeywords: [...row.ambiguousKeywords],
      }
    : {
        name: '',
        description: '',
        enabled: true,
        visible: true,
        sortOrder: 100,
        matchPriority: 100,
        keywords: [],
        excludedKeywords: [],
        ambiguousKeywords: [],
      };
}

/** 关键词按字面匹配，统一大小写和空白，不接受正则表达式语义。 */
export function industryPayload(draft: AdminIndustrySavePayload): AdminIndustrySavePayload {
  const words = (values: string[]) => [
    ...new Set(values.map((word) => word.trim().toLowerCase()).filter(Boolean)),
  ];
  return {
    ...draft,
    name: draft.name.trim(),
    description: draft.description.trim(),
    keywords: words(draft.keywords),
    excludedKeywords: words(draft.excludedKeywords),
    ambiguousKeywords: words(draft.ambiguousKeywords),
  };
}

/** 与服务端一致的草稿反馈；服务端仍是最终校验边界。 */
export function industryFormError(draft: AdminIndustrySavePayload): string {
  const value = industryPayload(draft);
  if (!value.name || value.name.length > 128) return '请填写 1 至 128 字的行业名称';
  if (value.description.length > 1000) return '行业说明不能超过 1000 字';
  for (const words of [value.keywords, value.excludedKeywords, value.ambiguousKeywords]) {
    if (words.length > 500 || words.some((word) => word.length > 100))
      return '每组最多 500 个词，每个词最多 100 字';
  }
  if (value.keywords.some((word) => value.excludedKeywords.includes(word)))
    return '包含词和排除词不能相同';
  if (value.ambiguousKeywords.some((word) => !value.keywords.includes(word)))
    return '歧义词必须先包含在关键词中';
  if (!Number.isInteger(value.sortOrder) || value.sortOrder < 0 || value.sortOrder > 100000)
    return '前台排序应为 0 至 100000 的整数';
  if (
    !Number.isInteger(value.matchPriority) ||
    value.matchPriority < 0 ||
    value.matchPriority > 10000
  )
    return '匹配优先级应为 0 至 10000 的整数';
  return '';
}
