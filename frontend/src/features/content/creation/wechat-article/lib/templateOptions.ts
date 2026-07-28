interface TemplateThemeColorMap {
  [key: string]: unknown;
}

type TemplateSource = {
  label?: string | null | undefined;
  name?: string | null | undefined;
  previewKind?: string | null | undefined;
  previewKey?: string | null | undefined;
  category?: string | null | undefined;
  meta?:
    | {
        themeColors?: TemplateThemeColorMap | undefined;
      }
    | null
    | undefined;
};

export type ArticleTemplatePayload = {
  systemTemplates?: TemplateSource[] | undefined;
  learnedTemplates?: TemplateSource[] | undefined;
};

export type ArticleTemplateOption = {
  label: string | null | undefined;
  value: string;
  raw: TemplateSource;
  scope: "system" | "learned";
  category: string;
};

export function buildArticleTemplateOptions(payload: ArticleTemplatePayload = {}): ArticleTemplateOption[] {
  const system = (payload.systemTemplates || []).map((item) => ({
    label: item.label,
    value: `${item.previewKind || "system_theme"}|${item.previewKey || item.name}`,
    raw: item,
    scope: "system" as const,
    category: item.category || "排版模板",
  }));
  const learned = (payload.learnedTemplates || [])
    .filter((item) => item.previewKey)
    .map((item) => ({
      label: item.name,
      value: `${item.previewKind || "learned_theme"}|${item.previewKey}`,
      raw: item,
      scope: "learned" as const,
      category: "用户学习",
    }));
  return [...system, ...learned];
}

export function buildTemplateCategoryOptions(templateOptions: ArticleTemplateOption[] = []) {
  const categories = Array.from(new Set(templateOptions.map((item) => item.category).filter(Boolean)));
  return ["全部分类", ...categories].map((item) => ({ label: item, value: item }));
}

export function filterTemplateOptionsByCategory(
  templateOptions: ArticleTemplateOption[] = [],
  category = "全部分类"
): ArticleTemplateOption[] {
  if (category === "全部分类") return templateOptions;
  return templateOptions.filter((item) => item.category === category);
}

export function selectedTemplateThemeColors(templateOption?: ArticleTemplateOption | null): TemplateThemeColorMap {
  return templateOption?.raw?.meta?.themeColors || {};
}

export function templateAssetPaletteHint(options: { show?: boolean; loading?: boolean } = {}): string {
  if (!options.show) return "";
  return options.loading
    ? "通用组件已经可用，模板专属组件还在补充加载。"
    : "先点右侧某一段，再点左侧组件会直接替换当前段落；拖动组件仍然是按位置插入。";
}
