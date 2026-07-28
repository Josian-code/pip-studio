export type HotspotExpansionCreationContext = {
  contentForm: string;
  coreViewpoint: string;
  hotspotId: string;
  outline: string;
  referenceLinks: string;
  riskTips: string;
  sourceType: "hotspot_expansion";
  targetAccountId: string;
  targetPlatformKey: string;
  title: string;
};

type RouteQueryRecord = Record<string, unknown>;

export type HotspotExpansionCreationForm = {
  contentForm?: string | undefined;
  coreViewpoint?: string | undefined;
  customTitle?: string | undefined;
  hotspotId?: string | undefined;
  hotspotTitle?: string | undefined;
  outline?: string | undefined;
  referenceLinks?: string | undefined;
  riskTips?: string | undefined;
  sourceType?: string | undefined;
  targetAccountId?: string | undefined;
  targetPlatformKey?: string | undefined;
};

function firstValue(value: unknown): unknown {
  return Array.isArray(value) ? value[0] : value;
}

function text(value: unknown): string {
  if (value === undefined || value === null) return "";
  return String(firstValue(value)).trim();
}

/**
 * 从文章创作页路由 query 中归一化热点拓展创作上下文。
 * @param query 路由 query 或普通记录。
 * @returns 热点拓展上下文；非热点拓展来源返回 null。
 */
export function normalizeHotspotExpansionCreationContext(
  query: RouteQueryRecord | null | undefined
): HotspotExpansionCreationContext | null {
  const sourceType = text(query?.["sourceType"]);
  if (sourceType !== "hotspot_expansion") return null;
  const hotspotId = text(query?.["hotspotItemId"]) || text(query?.["hotspotId"]);
  const title = text(query?.["title"]) || text(query?.["hotspot"]);
  return {
    sourceType: "hotspot_expansion",
    hotspotId,
    title,
    contentForm: text(query?.["contentForm"]),
    outline: text(query?.["outline"]),
    coreViewpoint: text(query?.["coreViewpoint"]),
    referenceLinks: text(query?.["referenceLinks"]),
    riskTips: text(query?.["riskTips"]),
    targetAccountId: text(query?.["targetAccountId"]),
    targetPlatformKey: text(query?.["targetPlatformKey"]),
  };
}

/**
 * 把热点拓展上下文写入文章创作表单的隐藏来源字段。
 * @param form 文章创作表单状态。
 * @param context 热点拓展上下文。
 */
export function applyHotspotExpansionCreationContext(
  form: HotspotExpansionCreationForm,
  context: HotspotExpansionCreationContext | null | undefined
) {
  if (!context) return;
  form.sourceType = context.sourceType;
  form.hotspotId = context.hotspotId;
  form.hotspotTitle = context.title;
  form.customTitle = context.title;
  form.contentForm = context.contentForm;
  form.coreViewpoint = context.coreViewpoint;
  form.outline = context.outline;
  form.referenceLinks = context.referenceLinks;
  form.riskTips = context.riskTips;
  form.targetAccountId = context.targetAccountId;
  form.targetPlatformKey = context.targetPlatformKey;
}

function appendText(formData: FormData, key: string, value: unknown) {
  formData.append(key, text(value));
}

/**
 * 把热点拓展隐藏来源字段追加到文章生成 FormData。
 * @param formData 文章生成表单数据。
 * @param form 文章创作表单状态。
 */
export function appendHotspotExpansionCreationFormData(
  formData: FormData,
  form: HotspotExpansionCreationForm | null | undefined
) {
  if (!form || form.sourceType !== "hotspot_expansion") return;
  appendText(formData, "hotspotItemId", form.hotspotId);
  appendText(formData, "contentForm", form.contentForm);
  appendText(formData, "coreViewpoint", form.coreViewpoint);
  appendText(formData, "outline", form.outline);
  appendText(formData, "referenceLinks", form.referenceLinks);
  appendText(formData, "riskTips", form.riskTips);
  appendText(formData, "targetAccountId", form.targetAccountId);
  appendText(formData, "targetPlatformKey", form.targetPlatformKey);
}
