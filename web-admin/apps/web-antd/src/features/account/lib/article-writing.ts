/** 创作页和账号配置共用的文章写法；自动不预设组织结构。 */
export const ARTICLE_WRITING_OPTIONS = ["观点解读", "案例讲解", "实用指南", "故事叙述", "对比评测"];

/** 历史结构与手法可能互补；只去除完全重复的内容，不猜测改写自由文本。 */
export function articleWritingValue(style?: string | null, structure?: string | null): string {
  return [...new Set([style?.trim(), structure?.trim()].filter(Boolean))].join("；");
}

/** 已知篇幅档位由字数控制，其余历史节奏要求继续可见保留。 */
export function isLegacyLengthPreset(value?: string | null): boolean {
  return ["简明扼要", "适度展开", "深入分析"].includes(value ?? "");
}
