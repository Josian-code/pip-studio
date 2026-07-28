const FALLBACK_PALETTE = {
  primary: "#07c160",
  secondary: "#1677ff",
  text: "#1f2d26",
  muted: "#63776d",
  background: "#ffffff",
  surface: "#f7fbf8",
  quoteBg: "#ecfdf3",
  quoteBorder: "#07c160",
  borderRadius: "16px",
};

type RgbColor = {
  b: number;
  g: number;
  r: number;
};
type ColorStats = {
  lightness: number;
  saturation: number;
};
type StyleMap = Record<string, string>;
type ThemePalette = {
  background: string;
  borderRadius: string;
  muted: string;
  primary: string;
  quoteBg: string;
  quoteBorder: string;
  secondary: string;
  surface: string;
  text: string;
};
export interface TemplateAssetRecord {
  [key: string]: unknown;
}
interface TemplateAssetItem extends TemplateAssetRecord {
  label?: unknown | undefined;
  meta?: TemplateAssetRecord | null | undefined;
  name?: unknown | undefined;
  preview_key?: unknown | undefined;
}
interface TemplateDesignDna extends TemplateAssetRecord {
  accent_colors?: unknown[] | undefined;
  background_colors?: unknown[] | undefined;
  card_styles?: unknown[] | undefined;
  gradients?: unknown[] | undefined;
  paragraph_styles?: unknown[] | undefined;
  primary_colors?: unknown[] | undefined;
  text_colors?: unknown[] | undefined;
  title_styles?: unknown[] | undefined;
}
interface TemplateMeta extends TemplateAssetRecord {
  engine_version?: unknown | undefined;
  extraction_mode?: unknown | undefined;
  template_name?: unknown | undefined;
  visual_summary?: unknown | undefined;
}
export interface TemplateComponentSlot extends TemplateAssetRecord {
  kind?: unknown | undefined;
  original?: unknown | undefined;
  type?: unknown | undefined;
}
export interface TemplateComponent extends TemplateAssetRecord {
  ai_schema?: TemplateAssetRecord | null | undefined;
  allowed_positions?: unknown | undefined;
  component_id?: unknown | undefined;
  component_level?: unknown | undefined;
  component_name?: unknown | undefined;
  component_origin?: unknown | undefined;
  component_role?: unknown | undefined;
  component_type?: unknown | undefined;
  componentOrigin?: unknown | undefined;
  contains_component_types?: unknown | undefined;
  insertable?: unknown | undefined;
  mock_data?: TemplateAssetRecord | null | undefined;
  normalized_html?: unknown | undefined;
  parent_component_id?: unknown | undefined;
  prototype_usage_count?: unknown | undefined;
  raw_html?: unknown | undefined;
  repeatable?: unknown | undefined;
  slots?: TemplateAssetRecord | null | undefined;
  source_usage_count?: unknown | undefined;
  visual_weight?: unknown | undefined;
  wechat_safe_html?: unknown | undefined;
}
export interface TemplateAssetPack extends TemplateAssetRecord {
  assets?: unknown | undefined;
  components?: TemplateComponent[] | undefined;
  design_dna?: TemplateDesignDna | null | undefined;
  slots?: TemplateAssetRecord | null | undefined;
  template_meta?: TemplateMeta | null | undefined;
}

function isRecord(value: unknown): value is TemplateAssetRecord {
  return Boolean(value && typeof value === "object");
}

function asArray(value: unknown): unknown[] {
  return Array.isArray(value) ? value : [];
}

function firstTruthy(...values: unknown[]): unknown {
  return values.find((value) => String(value || "").trim()) || "";
}

function toCssColor(value: unknown, fallback: string): string {
  const text = String(value || "").trim();
  return text || fallback;
}

function clampHex(value: unknown): string {
  const text = String(value || "").trim();
  return /^#([0-9a-f]{3}|[0-9a-f]{6}|[0-9a-f]{8})$/i.test(text) ? text : "";
}

function hexToRgb(hex: unknown): RgbColor | null {
  const value = clampHex(hex).replace("#", "");
  if (!value) return null;
  const normalized =
    value.length === 3
      ? value
          .split("")
          .map((part) => part + part)
          .join("")
      : value.slice(0, 6);
  const numeric = Number.parseInt(normalized, 16);
  if (!Number.isFinite(numeric)) return null;
  return {
    r: (numeric >> 16) & 255,
    g: (numeric >> 8) & 255,
    b: numeric & 255,
  };
}

function colorStats(color: unknown): ColorStats | null {
  const rgb = hexToRgb(color);
  if (!rgb) return null;
  const max = Math.max(rgb.r, rgb.g, rgb.b);
  const min = Math.min(rgb.r, rgb.g, rgb.b);
  return {
    saturation: max - min,
    lightness: (max + min) / 2,
  };
}

function isNeutralColor(color: unknown): boolean {
  const stats = colorStats(color);
  if (!stats) return true;
  return stats.saturation < 24 || stats.lightness < 34 || stats.lightness > 238;
}

function isSoftSurfaceColor(color: unknown): boolean {
  const stats = colorStats(color);
  return Boolean(stats && stats.lightness >= 188 && stats.saturation < 86);
}

function extractHexColors(value: unknown): string[] {
  return Array.from(String(value || "").matchAll(/#(?:[0-9a-f]{3}|[0-9a-f]{6}|[0-9a-f]{8})\b/gi))
    .map((match) => clampHex(match[0]))
    .filter(Boolean);
}

function flattenedColorCandidates(...groups: unknown[]): string[] {
  return groups
    .flatMap((group) => (Array.isArray(group) ? group : [group]))
    .flatMap((value) => extractHexColors(value));
}

function firstBrandColor(...groups: unknown[]): string {
  return flattenedColorCandidates(...groups).find((color) => !isNeutralColor(color)) || "";
}

function firstLightColor(...groups: unknown[]): string {
  return flattenedColorCandidates(...groups).find((color) => isSoftSurfaceColor(color)) || "";
}

function withAlpha(color: unknown, alpha: unknown, fallback: string): string {
  const rgb = hexToRgb(color);
  if (!rgb) return fallback;
  const safeAlpha = Math.max(0, Math.min(1, Number(alpha)));
  return `rgba(${rgb.r}, ${rgb.g}, ${rgb.b}, ${safeAlpha})`;
}

function parseInlineStyle(styleText: unknown): StyleMap {
  return String(styleText || "")
    .split(";")
    .map((entry) => entry.trim())
    .filter(Boolean)
    .reduce<StyleMap>((result, entry) => {
      const separatorIndex = entry.indexOf(":");
      if (separatorIndex <= 0) return result;
      const key = entry.slice(0, separatorIndex).trim().toLowerCase();
      const value = entry.slice(separatorIndex + 1).trim();
      if (key && value) {
        result[key] = value;
      }
      return result;
    }, {});
}

function stringifyInlineStyle(styleMap: TemplateAssetRecord | null | undefined): string {
  return Object.entries(styleMap || {})
    .filter(([, value]) => String(value || "").trim())
    .map(([key, value]) => `${key}:${String(value).trim()}`)
    .join(";");
}

function extractBorderColor(value: unknown): string {
  const text = String(value || "").trim();
  if (!text) return "";
  const match = text.match(/(#[0-9a-f]{3,8}|rgba?\([^)]+\)|hsla?\([^)]+\))/i);
  return match?.[1] || "";
}

function pxNumber(value: unknown): number | null {
  const match = String(value || "").match(/(-?\d+(?:\.\d+)?)\s*px\b/i);
  return match?.[1] ? Number(match[1]) : null;
}

function ensureMinPx(value: unknown, minPx: number): string {
  const current = pxNumber(value);
  if (current === null || current < minPx) return `${minPx}px`;
  return String(value);
}

function themePalette(item?: TemplateAssetItem | null, pack?: TemplateAssetPack | null): ThemePalette {
  const meta = isRecord(item?.meta) ? item.meta : {};
  const themeColors = isRecord(meta["theme_colors"]) ? meta["theme_colors"] : {};
  const design = isRecord(pack?.design_dna) ? pack.design_dna : {};
  const primaryColors = asArray(design.primary_colors);
  const accentColors = asArray(design.accent_colors);
  const backgroundColors = asArray(design.background_colors);
  const textColors = asArray(design.text_colors);
  const gradients = asArray(design.gradients);
  const cardStyles = asArray(design.card_styles);
  const titleStyles = asArray(design.title_styles);
  const primary = toCssColor(
    firstTruthy(
      themeColors["primary"],
      firstBrandColor(primaryColors, accentColors, gradients, cardStyles, titleStyles, backgroundColors)
    ),
    FALLBACK_PALETTE.primary
  );
  const secondaryCandidate = firstBrandColor(
    primaryColors.filter((color) => clampHex(color).toLowerCase() !== clampHex(primary).toLowerCase()),
    accentColors,
    gradients
  );
  const secondary = toCssColor(
    firstTruthy(themeColors["secondary"], secondaryCandidate, primary),
    FALLBACK_PALETTE.secondary
  );
  const text = toCssColor(firstTruthy(themeColors["text"], textColors[0]), FALLBACK_PALETTE["text"]);
  const muted = toCssColor(firstTruthy(themeColors["text_light"], textColors[1]), FALLBACK_PALETTE.muted);
  const background = toCssColor(
    firstTruthy(themeColors["background"], firstLightColor(backgroundColors, cardStyles)),
    FALLBACK_PALETTE.background
  );
  const quoteBg = toCssColor(
    firstTruthy(
      themeColors["quote_bg"],
      firstLightColor(backgroundColors.slice(1), cardStyles),
      withAlpha(primary, 0.08, "")
    ),
    FALLBACK_PALETTE.quoteBg
  );
  const quoteBorder = toCssColor(firstTruthy(themeColors["quote_border"], primary), FALLBACK_PALETTE.quoteBorder);
  return {
    primary,
    secondary,
    text,
    muted,
    background,
    surface: withAlpha(primary, 0.05, FALLBACK_PALETTE.surface),
    quoteBg,
    quoteBorder,
    borderRadius: String(themeColors["border_radius"] || FALLBACK_PALETTE.borderRadius),
  };
}

function componentId(namespace: unknown, suffix: unknown): string {
  return `${namespace}:${suffix}`;
}

function commonSlots(): Record<string, TemplateComponentSlot> {
  return {
    title: { kind: "section_title" },
    subtitle: { kind: "body_text" },
    text: { kind: "body_text" },
    quote: { kind: "quote" },
    item_a: { kind: "list_item" },
    item_b: { kind: "list_item" },
    item_c: { kind: "list_item" },
    caption: { kind: "image_alt" },
    label: { kind: "label" },
    value: { kind: "data_value" },
    cta: { kind: "body_text" },
  };
}

function headingComponentType(component: TemplateComponent | null | undefined): string {
  const componentType = String(component?.component_type || "").trim();
  if (componentType !== "section_header") return componentType;
  const html = String(
    component?.wechat_safe_html || component?.normalized_html || component?.raw_html || ""
  ).toLowerCase();
  if (!/<h[12]\b/.test(html) && /<h[34]\b/.test(html)) {
    return "subsection_header";
  }
  return componentType;
}

function isHeadingComponentType(componentType: unknown): boolean {
  return ["section_header", "subsection_header"].includes(
    String(componentType || "")
      .trim()
      .toLowerCase()
  );
}

function headingTagName(component: TemplateComponent | null | undefined): string {
  const html = String(
    component?.wechat_safe_html || component?.normalized_html || component?.raw_html || ""
  ).toLowerCase();
  const match = html.match(/<h([1-6])\b/);
  return match ? `h${match[1]}` : "";
}

function headingComponentName(component: TemplateComponent | null | undefined): string {
  const tagName = headingTagName(component);
  if (tagName === "h4" || tagName === "h5" || tagName === "h6") return "小标题";
  if (tagName === "h3") return "中标题";
  if (tagName === "h1" || tagName === "h2") return "大标题";
  const componentType = String(component?.component_type || "")
    .trim()
    .toLowerCase();
  if (componentType === "section_header") return "大标题";
  if (componentType === "subsection_header") return "中标题";
  return String(component?.component_name || "标题");
}

function buildCommonComponents(palette: ThemePalette, namespace = "common"): TemplateComponent[] {
  const softBorder = withAlpha(palette.primary, 0.12, "rgba(7, 193, 96, 0.12)");
  const strongBorder = withAlpha(palette.primary, 0.24, "rgba(7, 193, 96, 0.24)");
  const strongFill = withAlpha(palette.primary, 0.08, "rgba(7, 193, 96, 0.08)");
  const titleStyle = `margin:0 0 18px;padding-left:14px;border-left:4px solid ${palette.primary};border-bottom:0;color:${palette.text};font-size:30px;line-height:1.28;font-weight:800;letter-spacing:0;`;
  const subTitleStyle = `margin:0 0 15px;padding-left:12px;border-left:4px solid ${palette.primary};border-bottom:0;color:${palette.text};font-size:26px;line-height:1.35;font-weight:750;letter-spacing:0;`;
  const smallTitleStyle = `margin:0 0 12px;padding-left:10px;border-left:3px solid ${palette.primary};border-bottom:0;color:${palette.text};font-size:22px;line-height:1.45;font-weight:700;letter-spacing:0;`;
  const paragraphStyle = `margin:0 0 18px;color:${palette.text};font-size:16px;line-height:1.9;letter-spacing:0;`;
  const quoteStyle = `margin:0 0 20px;padding:16px 18px;border-left:4px solid ${palette.quoteBorder};border-radius:${palette.borderRadius};background:${palette.quoteBg};color:${palette.text};font-size:16px;line-height:1.85;`;
  const listStyle = `margin:0 0 20px;padding:0 0 0 22px;color:${palette.text};font-size:16px;line-height:1.85;`;
  const calloutStyle = `margin:0 0 20px;padding:16px 18px;border:1px solid ${strongBorder};border-radius:${palette.borderRadius};background:${palette.surface};color:${palette.text};font-size:15px;line-height:1.8;`;
  const dataTableStyle = `width:100%;margin:0 0 20px;border-collapse:separate;border-spacing:0;border:1px solid ${strongBorder};border-radius:${palette.borderRadius};overflow:hidden;background:${palette.background};`;
  const dataCellStyle = `padding:14px 16px;border-bottom:1px solid ${softBorder};color:${palette.text};font-size:15px;line-height:1.75;`;
  const dataLabelStyle = `display:block;margin-bottom:6px;color:${palette.muted};font-size:12px;font-weight:600;letter-spacing:0;`;
  const dataValueStyle = `display:block;color:${palette.primary};font-size:28px;font-weight:700;line-height:1.15;`;
  const ctaStyle = `margin:0 0 20px;padding:18px 20px;border-radius:${palette.borderRadius};background:${strongFill};border:1px solid ${strongBorder};color:${palette.text};font-size:15px;line-height:1.8;`;
  const buttonStyle = `display:inline-block;margin-top:10px;padding:8px 14px;border-radius:999px;background:${palette.primary};color:#fff;font-size:13px;font-weight:700;`;
  const imageBlockStyle = `margin:0 0 20px;text-align:center;color:${palette.text};`;
  const imagePlaceholderStyle = `display:flex;align-items:center;justify-content:center;width:100%;aspect-ratio:16/9;border:1px dashed ${strongBorder};border-radius:${palette.borderRadius};background:${palette.surface};color:${palette.muted};font-size:14px;font-weight:700;line-height:1.4;cursor:pointer;box-sizing:border-box;`;
  const imagePlaceholderInnerStyle = `display:inline-flex;align-items:center;justify-content:center;width:72px;height:72px;border-radius:14px;background:${withAlpha(palette.primary, 0.1, "rgba(7, 193, 96, 0.1)")};color:${palette.primary};font-size:28px;line-height:1;`;
  const imageCaptionStyle = `display:block;margin-top:8px;color:${palette.muted};font-size:12px;line-height:1.7;`;

  return [
    {
      component_id: componentId(namespace, "paragraph"),
      component_type: "paragraph_block",
      component_name: "正文段落",
      component_origin: "system",
      component_role: "适合快速插入一段正文，后续直接点文字改内容。",
      component_level: 1,
      repeatable: true,
      visual_weight: "normal",
      allowed_positions: ["body", "section"],
      slots: commonSlots(),
      mock_data: {
        text: "这里是一段可以直接替换的正文内容，适合放观点、分析和承上启下的过渡段。",
      },
      normalized_html: `<p style="${paragraphStyle}">{{text}}</p>`,
    },
    {
      component_id: componentId(namespace, "heading-1"),
      component_type: "section_header",
      component_name: "大标题",
      component_origin: "system",
      component_role: "适合开启一个大段落或新章节。",
      component_level: 1,
      repeatable: true,
      visual_weight: "strong",
      allowed_positions: ["body", "section_start"],
      slots: commonSlots(),
      mock_data: {
        title: "这里是大标题",
      },
      normalized_html: `<h2 style="${titleStyle}">{{title}}</h2>`,
    },
    {
      component_id: componentId(namespace, "heading-2"),
      component_type: "subsection_header",
      component_name: "中标题",
      component_origin: "system",
      component_role: "适合正文中的次级分隔。",
      component_level: 2,
      repeatable: true,
      visual_weight: "medium",
      allowed_positions: ["body", "section"],
      slots: commonSlots(),
      mock_data: {
        title: "这里是中标题",
      },
      normalized_html: `<h3 style="${subTitleStyle}">{{title}}</h3>`,
    },
    {
      component_id: componentId(namespace, "heading-3"),
      component_type: "subsection_header",
      component_name: "小标题",
      component_origin: "system",
      component_role: "适合正文内部更轻的局部分隔。",
      component_level: 3,
      repeatable: true,
      visual_weight: "low",
      allowed_positions: ["body", "section"],
      slots: commonSlots(),
      mock_data: {
        title: "这里是小标题",
      },
      normalized_html: `<h4 style="${smallTitleStyle}">{{title}}</h4>`,
    },
    {
      component_id: componentId(namespace, "quote"),
      component_type: "quote",
      component_name: "引用块",
      component_origin: "system",
      component_role: "适合放一句需要强调的判断或引用。",
      component_level: 1,
      repeatable: true,
      visual_weight: "strong",
      allowed_positions: ["body", "section"],
      slots: commonSlots(),
      mock_data: {
        quote: "这里是一句值得被单独提出来的判断，用户拖进去后可以直接点这句话修改。",
      },
      normalized_html: `<blockquote style="${quoteStyle}">{{quote}}</blockquote>`,
    },
    {
      component_id: componentId(namespace, "list"),
      component_type: "list_card",
      component_name: "要点列表",
      component_origin: "system",
      component_role: "适合做 3 条要点、结论拆分或步骤说明。",
      component_level: 1,
      repeatable: true,
      visual_weight: "normal",
      allowed_positions: ["body", "section"],
      slots: commonSlots(),
      mock_data: {
        item_a: "第一条要点，适合放一个明确观点。",
        item_b: "第二条要点，适合补充例子或解释。",
        item_c: "第三条要点，适合收束或给行动建议。",
      },
      normalized_html: `<ul style="${listStyle}"><li>{{item_a}}</li><li>{{item_b}}</li><li>{{item_c}}</li></ul>`,
    },
    {
      component_id: componentId(namespace, "callout"),
      component_type: "key_point",
      component_name: "重点提示",
      component_origin: "system",
      component_role: "适合强调一个简短判断或风险提醒。",
      component_level: 1,
      repeatable: true,
      visual_weight: "medium",
      allowed_positions: ["body", "section"],
      slots: commonSlots(),
      mock_data: {
        title: "重点提示",
        text: "这部分适合写一条需要读者停一下看的提醒、结论或者经验判断。",
      },
      normalized_html: `<blockquote style="${calloutStyle}"><strong style="display:block;margin-bottom:8px;color:${palette.primary};font-size:14px;">{{title}}</strong>{{text}}</blockquote>`,
    },
    {
      component_id: componentId(namespace, "image"),
      component_type: "image_card",
      component_name: "图片组件",
      component_origin: "system",
      component_role: "上方是图片占位块，下方是小字说明；拖进正文后点图片块上传或 AI 生成。",
      component_level: 1,
      repeatable: true,
      visual_weight: "normal",
      allowed_positions: ["body", "section"],
      slots: commonSlots(),
      mock_data: {
        caption: "图片说明小字，可以直接改成图注。",
      },
      normalized_html: `<p data-template-block="image" data-pip-image-component="1" style="${imageBlockStyle}"><span data-pip-image-placeholder="1" style="${imagePlaceholderStyle}"><span style="${imagePlaceholderInnerStyle}">+</span></span><span data-pip-image-caption="1" style="${imageCaptionStyle}">{{caption}}</span></p>`,
    },
    {
      component_id: componentId(namespace, "data"),
      component_type: "data_card",
      component_name: "数据卡",
      component_origin: "system",
      component_role: "适合展示一个关键数字和简短说明。",
      component_level: 1,
      repeatable: true,
      visual_weight: "strong",
      allowed_positions: ["body", "section"],
      slots: commonSlots(),
      mock_data: {
        label: "关键指标",
        value: "42%",
        text: "这里补一两句解释，说明这个数字意味着什么。",
      },
      normalized_html: `<table style="${dataTableStyle}"><tbody><tr><td style="${dataCellStyle}"><span style="${dataLabelStyle}">{{label}}</span><span style="${dataValueStyle}">{{value}}</span><span style="display:block;margin-top:8px;color:${palette.muted};font-size:13px;line-height:1.7;">{{text}}</span></td></tr></tbody></table>`,
    },
    {
      component_id: componentId(namespace, "cta"),
      component_type: "conclusion",
      component_name: "结尾 CTA",
      component_origin: "system",
      component_role: "适合收尾总结和引导读者互动。",
      component_level: 1,
      repeatable: true,
      visual_weight: "medium",
      allowed_positions: ["body_end"],
      slots: commonSlots(),
      mock_data: {
        title: "最后留一个问题",
        cta: "如果你也在做类似判断，可以把你的观察写在这里，或者把这段改成评论区引导语。",
      },
      normalized_html: `<blockquote style="${ctaStyle}"><strong style="display:block;margin-bottom:8px;font-size:16px;color:${palette.text};">{{title}}</strong><span>{{cta}}</span><span style="${buttonStyle}">继续补充</span></blockquote>`,
    },
  ];
}

function templateParagraphStyle(realPack: TemplateAssetPack | null | undefined, palette: ThemePalette): string {
  const styles = asArray(realPack?.design_dna?.paragraph_styles);
  const picked =
    styles.find(
      (style) => /text-indent\s*:/i.test(String(style || "")) && /font-size\s*:/i.test(String(style || ""))
    ) ||
    styles.find((style) => /font-size\s*:/i.test(String(style || ""))) ||
    "";
  const styleMap = parseInlineStyle(picked);
  styleMap["margin"] = styleMap["margin"] || "0 0 18px";
  styleMap["color"] = styleMap["color"] || palette.text;
  styleMap["font-size"] = styleMap["font-size"] || "16px";
  styleMap["line-height"] = styleMap["line-height"] || "1.9";
  styleMap["letter-spacing"] = "0";
  return stringifyInlineStyle(styleMap);
}

function buildTemplateParagraphComponent(
  realPack: TemplateAssetPack | null | undefined,
  palette: ThemePalette,
  namespace = "template"
): TemplateComponent {
  return {
    component_id: componentId(`synthetic-template:${namespace}`, "paragraph"),
    component_type: "paragraph_block",
    component_name: "正文段落",
    component_origin: "template",
    component_role: "适合承载普通正文段落，保持当前模板的正文阅读节奏。",
    component_level: 1,
    repeatable: true,
    visual_weight: "normal",
    allowed_positions: ["body", "section"],
    slots: {
      text: { type: "string", kind: "paragraph", label: "正文", required: true },
    },
    mock_data: {
      text: "这里是一段可直接替换的正文内容，适合放观点、分析和承上启下的过渡段。",
    },
    normalized_html: `<p style="${templateParagraphStyle(realPack, palette)}">{{text}}</p>`,
  };
}

function templateComponentsWithBodyFallback(
  realComponents: TemplateComponent[] | null | undefined,
  realPack: TemplateAssetPack | null | undefined,
  palette: ThemePalette,
  namespace: string
): TemplateComponent[] {
  const components = Array.isArray(realComponents) ? [...realComponents] : [];
  const hasTemplateComponent = components.some(
    (component) => String(component?.component_type || "").trim() && component?.component_type !== "page_container"
  );
  const hasTemplateParagraph = components.some(
    (component) => String(component?.component_type || "").trim() === "paragraph_block"
  );
  if (hasTemplateComponent && !hasTemplateParagraph) {
    components.push(buildTemplateParagraphComponent(realPack, palette, namespace));
  }
  return components;
}

function dedupeComponents(components: TemplateComponent[]): TemplateComponent[] {
  const seen = new Set<string>();
  return components.filter((component) => {
    const key = [
      component?.component_id,
      component?.component_type,
      component?.component_name,
      component?.wechat_safe_html || component?.normalized_html || component?.raw_html || "",
    ].join("|");
    if (seen.has(key)) return false;
    seen.add(key);
    return true;
  });
}

function normalizeComponentForDisplay(component: TemplateComponent): TemplateComponent {
  if (!component || typeof component !== "object") return component;
  const componentOrigin =
    component.component_origin ||
    (String(component.component_id || "").startsWith("synthetic:") ? "system" : "template");
  const componentType =
    componentOrigin === "template" ? String(component.component_type || "").trim() : headingComponentType(component);
  const componentName =
    componentOrigin === "system" && isHeadingComponentType(componentType)
      ? headingComponentName(component)
      : component.component_name || "";
  const displayHtml =
    componentOrigin === "template"
      ? component.normalized_html || component.raw_html || component.wechat_safe_html || ""
      : component.wechat_safe_html || component.normalized_html || component.raw_html || "";
  const slotEntries = Object.entries(component.slots || {}).map(([slotKey, spec]) => {
    const slot = isRecord(spec) ? spec : {};
    return {
      slot_key: slotKey,
      kind: String(slot["kind"] || slot["type"] || "text"),
      type: String(slot["type"] || "string"),
    };
  });
  return {
    ...component,
    component_type: componentType,
    component_name: componentName,
    component_origin: componentOrigin,
    wechat_safe_html: displayHtml,
    ai_schema:
      component.ai_schema && typeof component.ai_schema === "object"
        ? { ...component.ai_schema, component_type: componentType || component.ai_schema["component_type"] || "" }
        : {
            component_id: component.component_id || "",
            component_type: componentType || "",
            component_name: componentName,
            content_shape: "generic",
            use_when: component.component_role || "",
            allowed_positions: Array.isArray(component.allowed_positions) ? component.allowed_positions : [],
            repeatable: Boolean(component.repeatable),
            visual_weight: component.visual_weight || "normal",
            slot_schema: slotEntries,
          },
  };
}

export function buildDisplayTemplateAssetPack(
  item?: TemplateAssetItem | null | undefined,
  realPack?: TemplateAssetPack | null
): TemplateAssetPack | null {
  if (!item && !realPack) return null;
  const palette = themePalette(item, realPack);
  const namespace =
    String(item?.preview_key || item?.name || realPack?.template_meta?.template_name || "common").trim() || "common";
  const commonComponents = buildCommonComponents(palette, `synthetic:${namespace}`);
  const realComponents = templateComponentsWithBodyFallback(realPack?.components, realPack, palette, namespace);
  const components = dedupeComponents([...commonComponents, ...realComponents]).map((component) =>
    normalizeComponentForDisplay(component)
  );
  return {
    ...(realPack || {}),
    template_meta: {
      ...(realPack?.template_meta || {}),
      template_name: realPack?.template_meta?.template_name || item?.label || item?.name || "通用写作组件",
      visual_summary: realPack?.template_meta?.visual_summary || "",
      extraction_mode: realPack?.template_meta?.extraction_mode || "synthetic-common",
      engine_version: realPack?.template_meta?.engine_version || "template-asset-synthetic-common",
    },
    design_dna: {
      ...(realPack?.design_dna || {}),
      primary_colors: realPack?.design_dna?.primary_colors || [palette.primary, palette.secondary],
      background_colors: realPack?.design_dna?.background_colors || [palette.background, palette.surface],
      text_colors: realPack?.design_dna?.text_colors || [palette.text, palette.muted],
    },
    components,
    assets: Array.isArray(realPack?.assets) ? realPack.assets : [],
    slots: realPack?.slots && typeof realPack.slots === "object" ? realPack.slots : {},
  };
}

export function normalizeTemplateComponentHtml(
  component: TemplateComponent | null | undefined,
  hydratedHtml: unknown
): string {
  const html = String(hydratedHtml || "").trim();
  if (!html) return "";
  if (String(component?.component_origin || component?.componentOrigin || "").trim() === "template") {
    return html;
  }
  if (!isHeadingComponentType(component?.component_type)) {
    return html;
  }
  if (typeof window === "undefined" || typeof window.DOMParser !== "function") {
    return html;
  }

  const doc = new window.DOMParser().parseFromString(`<div data-component-root="1">${html}</div>`, "text/html");
  const root = doc.querySelector("[data-component-root='1']");
  if (!root) return html;

  root.querySelectorAll("h2, h3, h4").forEach((node) => {
    const styles = parseInlineStyle(node.getAttribute("style") || "");
    const tagName = String(node.tagName || "").toLowerCase();
    const scale =
      tagName === "h2"
        ? { fontSize: 30, lineHeight: "1.28", weight: "800", margin: "0 0 18px" }
        : tagName === "h3"
          ? { fontSize: 26, lineHeight: "1.35", weight: "750", margin: "0 0 15px" }
          : { fontSize: 22, lineHeight: "1.45", weight: "700", margin: "0 0 12px" };
    const headingColor = String(firstTruthy(clampHex(styles["color"]), FALLBACK_PALETTE.text) || FALLBACK_PALETTE.text);
    const borderWidth = tagName === "h4" ? "3px" : "4px";
    const paddingLeft = tagName === "h4" ? "10px" : tagName === "h3" ? "12px" : "14px";
    delete styles["border-bottom"];
    delete styles["border-bottom-color"];
    delete styles["border-bottom-style"];
    delete styles["border-bottom-width"];
    delete styles["padding-bottom"];
    delete styles["background-image"];
    delete styles["background"];
    styles["margin"] = styles["margin"] || scale["margin"];
    styles["color"] = styles["color"] || headingColor;
    styles["padding-left"] = styles["padding-left"] || paddingLeft;
    styles["border-left"] = styles["border-left"] || `${borderWidth} solid ${FALLBACK_PALETTE.primary}`;
    styles["font-size"] = ensureMinPx(styles["font-size"], scale.fontSize);
    styles["font-weight"] = styles["font-weight"] || scale.weight;
    styles["display"] = "block";
    styles["letter-spacing"] = "0";
    if (!styles["line-height"]) {
      styles["line-height"] = scale.lineHeight;
    }
    node.setAttribute("style", stringifyInlineStyle(styles));
  });

  return root.innerHTML.trim();
}

export function templateDisplayComponentCount(
  item?: TemplateAssetItem | null | undefined,
  realPack?: TemplateAssetPack | null
): number {
  const commonCount = buildCommonComponents(themePalette(item, realPack), "count-only").length;
  if (Array.isArray(realPack?.components)) {
    return dedupeComponents([
      ...buildCommonComponents(themePalette(item, realPack), "count-only"),
      ...realPack.components,
    ]).length;
  }
  const itemMeta = isRecord(item?.meta) ? item.meta : {};
  const assetPackMeta = isRecord(itemMeta["asset_pack"]) ? itemMeta["asset_pack"] : {};
  const hintedRealCount = Number(assetPackMeta["component_count"] || 0);
  return commonCount + Math.max(0, hintedRealCount);
}
