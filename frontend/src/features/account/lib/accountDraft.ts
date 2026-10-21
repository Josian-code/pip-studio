/** 只应用本地修改到最新记录；数组和画布均整体替换，保留他人修改的其他字段。 */
export function mergeAccountDraft<T>(base: T, draft: T, latest: T, path = ""): T {
  if (JSON.stringify(base) === JSON.stringify(draft)) return latest;
  if (!isObject(base) || !isObject(draft) || !isObject(latest) || path.endsWith(".canvas")) return draft;
  const result: Record<string, unknown> = { ...latest };
  for (const key of new Set([...Object.keys(base), ...Object.keys(draft)])) {
    const value = mergeAccountDraft(base[key], draft[key], latest[key], path ? `${path}.${key}` : key);
    if (value === undefined) delete result[key];
    else result[key] = value;
  }
  return result as T;
}

export interface AccountDraftDifference {
  path: string;
  latest: unknown;
  draft: unknown;
  localChanged: boolean;
}

/** 展示保存前后与草稿的差异，秘密不属于此资料结构。 */
export function accountDraftDifferences(base: unknown, draft: unknown, latest: unknown, path = ""): AccountDraftDifference[] {
  if (JSON.stringify(base) === JSON.stringify(draft) && JSON.stringify(base) === JSON.stringify(latest)) return [];
  if (!isObject(base) || !isObject(draft) || !isObject(latest) || path.endsWith(".canvas")) {
    return [{ path, latest, draft, localChanged: JSON.stringify(base) !== JSON.stringify(draft) }];
  }
  return [...new Set([...Object.keys(base), ...Object.keys(draft), ...Object.keys(latest)])]
    .flatMap((key) => accountDraftDifferences(base[key], draft[key], latest[key], path ? `${path}.${key}` : key));
}

function isObject(value: unknown): value is Record<string, unknown> {
  return value != null && typeof value === "object" && !Array.isArray(value);
}
