import { describe, expect, it } from "vitest";

import {
  buildArticleTemplateOptions,
  buildTemplateCategoryOptions,
  filterTemplateOptionsByCategory,
  selectedTemplateThemeColors,
  templateAssetPaletteHint,
} from "./templateOptions";

describe("templateOptions", () => {
  it("builds system and learned template options with existing defaults", () => {
    expect(
      buildArticleTemplateOptions({
        systemTemplates: [
          { label: "专业排版", name: "professional-clean", category: "系统模板" },
          { label: "HTML 模板", name: "html", previewKind: "html_template", previewKey: "hero" },
        ],
        learnedTemplates: [{ name: "学习模板", previewKey: "learned-key" }, { name: "缺少 key 的学习模板" }],
      })
    ).toEqual([
      {
        label: "专业排版",
        value: "system_theme|professional-clean",
        raw: { label: "专业排版", name: "professional-clean", category: "系统模板" },
        scope: "system",
        category: "系统模板",
      },
      {
        label: "HTML 模板",
        value: "html_template|hero",
        raw: { label: "HTML 模板", name: "html", previewKind: "html_template", previewKey: "hero" },
        scope: "system",
        category: "排版模板",
      },
      {
        label: "学习模板",
        value: "learned_theme|learned-key",
        raw: { name: "学习模板", previewKey: "learned-key" },
        scope: "learned",
        category: "用户学习",
      },
    ]);
  });

  it("builds category options and filters by category", () => {
    const options = buildArticleTemplateOptions({
      systemTemplates: [
        { label: "A", name: "a", category: "系统模板" },
        { label: "B", name: "b", category: "排版模板" },
        { label: "C", name: "c", category: "系统模板" },
      ],
    });

    expect(buildTemplateCategoryOptions(options)).toEqual([
      { label: "全部分类", value: "全部分类" },
      { label: "系统模板", value: "系统模板" },
      { label: "排版模板", value: "排版模板" },
    ]);
    expect(filterTemplateOptionsByCategory(options, "全部分类")).toBe(options);
    expect(filterTemplateOptionsByCategory(options, "系统模板").map((item) => item.label)).toEqual(["A", "C"]);
  });

  it("returns selected template theme colors with empty fallback", () => {
    const options = buildArticleTemplateOptions({
      systemTemplates: [{ label: "A", name: "a", meta: { themeColors: { primary: "#111111" } } }],
    });

    expect(selectedTemplateThemeColors(options[0])).toEqual({ primary: "#111111" });
    expect(selectedTemplateThemeColors(null)).toEqual({});
  });

  it("keeps template asset palette hint copy unchanged", () => {
    expect(templateAssetPaletteHint({ show: false })).toBe("");
    expect(templateAssetPaletteHint({ show: true, loading: true })).toBe(
      "通用组件已经可用，模板专属组件还在补充加载。"
    );
    expect(templateAssetPaletteHint({ show: true, loading: false })).toBe(
      "先点右侧某一段，再点左侧组件会直接替换当前段落；拖动组件仍然是按位置插入。"
    );
  });
});
