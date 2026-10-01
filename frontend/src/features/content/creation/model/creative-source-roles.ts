import type { CreativeSourceRole } from "../api/creative-brief.api";

/** 资料用途选择；为空保留旧稿含义，不能暗中改成“已核实事实”。 */
export const CREATIVE_SOURCE_ROLE_OPTIONS: { value: CreativeSourceRole | ""; label: string }[] = [
  { value: "", label: "请选择资料用途" },
  { value: "requiredFact", label: "必须依据的事实" },
  { value: "referenceCase", label: "参考案例" },
  { value: "brandAttachment", label: "品牌附件" },
  { value: "visualReference", label: "仅作视觉参考" },
];

/** 稳定协议值校验；不接受 UI 临时标签代替角色。 */
export function isCreativeSourceRole(value: unknown): value is CreativeSourceRole {
  return typeof value === "string" && value !== ""
    && CREATIVE_SOURCE_ROLE_OPTIONS.some((option) => option.value === value);
}

/** 历史未指定角色如实展示，不推断授权或事实核验。 */
export function creativeSourceRoleLabel(role: CreativeSourceRole | null | undefined) {
  return CREATIVE_SOURCE_ROLE_OPTIONS.find((option) => option.value === role)?.label ?? "未指定用途";
}
