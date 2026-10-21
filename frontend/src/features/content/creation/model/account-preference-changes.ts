import type { AccountProfile } from "@/features/account";
import type { CreativeRequirements } from "../api/creative-brief.api";

/** 可以由用户明确保存的长期画像字段；临时备注、尺寸和张数不在此列。 */
export const ACCOUNT_PREFERENCE_FIELDS = [
  { field: "positioning", label: "账号定位" },
  { field: "audience", label: "目标受众" },
  { field: "domain", label: "领域" },
  { field: "languageTag", label: "语言" },
  { field: "writingPersona", label: "表达角色" },
  { field: "writingStyle", label: "表达手法" },
  { field: "visualStyle", label: "视觉风格" },
  { field: "tone", label: "语气" },
  { field: "topics", label: "主题关键词" },
  { field: "avoidTerms", label: "禁用词与表达" },
  { field: "mustPreserve", label: "必须保留的信息" },
] as const;

export type AccountPreferenceField = typeof ACCOUNT_PREFERENCE_FIELDS[number]["field"];
type PreferenceValue = string | string[];
export interface AccountPreferenceChange {
  field: AccountPreferenceField;
  label: string;
  before: PreferenceValue;
  after: PreferenceValue;
}

function currentValue(profile: AccountProfile, field: AccountPreferenceField): PreferenceValue {
  return field === "tone" || field === "avoidTerms" || field === "mustPreserve"
    ? profile.constraints[field] : profile[field];
}

/** 只提议用户本次明确填写的变化；保留规则合并，不能通过本动作清空保护项。 */
export function accountPreferenceChanges(profile: AccountProfile, requirements: CreativeRequirements) {
  return ACCOUNT_PREFERENCE_FIELDS.flatMap(({ field, label }): AccountPreferenceChange[] => {
    const value = requirements[field];
    if (value == null) return [];
    const before = currentValue(profile, field);
    const after = field === "mustPreserve"
      ? [...new Set([...profile.constraints.mustPreserve, ...(value as string[])])]
      : Array.isArray(value) ? [...value] : value;
    return JSON.stringify(before) === JSON.stringify(after) ? [] : [{
      field, label, before: Array.isArray(before) ? [...before] : before, after,
    }];
  });
}

/** 从已审阅的变化中选择写入项，不再读取可能已变化的本次要求。 */
export function applyAccountPreferenceChanges(
  profile: AccountProfile,
  changes: AccountPreferenceChange[],
  selected: AccountPreferenceField[],
): AccountProfile {
  const next: AccountProfile = {
    ...profile, topics: [...profile.topics],
    constraints: { ...profile.constraints, avoidTerms: [...profile.constraints.avoidTerms],
      mustPreserve: [...profile.constraints.mustPreserve] },
  };
  for (const { field, after } of changes) {
    if (!selected.includes(field)) continue;
    if (field === "tone") next.constraints.tone = after as string;
    else if (field === "avoidTerms" || field === "mustPreserve") next.constraints[field] = [...after as string[]];
    else if (field === "topics") next.topics = [...after as string[]];
    else next[field] = after as string;
  }
  return next;
}
