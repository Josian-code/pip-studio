/** 创作页和账号配置共用的文章写法；自动不预设组织结构。 */
export const ARTICLE_WRITING_OPTIONS = ["观点解读", "案例讲解", "实用指南", "故事叙述", "对比评测"];

const writingHints: Record<string, string> = {
  观点解读: "先说你的判断，再给依据和例外。可以补充一个你不认同的常见说法。",
  案例讲解: "从一个真实案例讲起，交代当时的选择和结果。缺少结果时会留待核实。",
  实用指南: "先回答读者眼下的问题，再给下一步行动，提醒容易漏掉的条件。",
  故事叙述: "用资料里确有其事的细节串起经过，不会凭空添加对白或亲历。",
  对比评测: "用同一标准对照选项，写清各自适合谁。没有可比依据时保留判断。",
  custom: "以你的大纲为主。可以指定开头、顺序和一定要说清的一件事。",
};

export function articleWritingHint(style?: string | null): string {
  const preset = style?.split("；", 1)[0] ?? "";
  return style ? writingHints[preset] ?? writingHints["custom"]! : "根据读者的问题和现有资料安排结构，短消息可以直接说清变化。";
}

/** 历史结构与手法可能互补；只去除完全重复的内容，不猜测改写自由文本。 */
export function articleWritingValue(style?: string | null, structure?: string | null): string {
  return [...new Set([style?.trim(), structure?.trim()].filter(Boolean))].join("；");
}

/** 已知篇幅档位由字数控制，其余历史节奏要求继续可见保留。 */
export function isLegacyLengthPreset(value?: string | null): boolean {
  return ["简明扼要", "适度展开", "深入分析"].includes(value ?? "");
}
