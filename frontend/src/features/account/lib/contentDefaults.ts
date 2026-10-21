import type { AccountContentDefaults, AccountProfileSnapshot } from "../api/account-profile.api";

/** 将历史图片比例、数量作为默认值读取；v3 的明确清空不再回退旧字段。 */
export function accountContentDefaults(snapshot: AccountProfileSnapshot | null): AccountContentDefaults {
  if (!snapshot) return {};
  if (snapshot.profile.contentDefaults != null || snapshot.schemaVersion >= 3) {
    return JSON.parse(JSON.stringify(snapshot.profile.contentDefaults ?? {})) as AccountContentDefaults;
  }
  const image = snapshot.profile.mediaPreferences?.image;
  if (!image) return {};
  const ratio = image.aspectRatio?.match(/^(\d+)\s*[:：]\s*(\d+)$/u);
  const ratioWidth = Number(ratio?.[1]);
  const ratioHeight = Number(ratio?.[2]);
  const validRatio = ratioWidth > 0 && ratioHeight > 0;
  const validCount = image.imageCount != null && Number.isInteger(image.imageCount) && image.imageCount >= 1 && image.imageCount <= 20;
  return validRatio || validCount ? { image: {
    ...(validRatio ? { canvas: { mode: "ratio", ratioWidth, ratioHeight } } : {}),
    ...(validCount ? { imageCount: image.imageCount! } : {}),
  } } : {};
}

/** 逐字段继承平台建议，画布作为一个互斥组整体替换。 */
export function effectiveContentDefaults(snapshot: AccountProfileSnapshot | null): AccountContentDefaults {
  const result: AccountContentDefaults = {};
  const own = accountContentDefaults(snapshot);
  const suggested = snapshot?.platformContentDefaults ?? {};
  for (const module of ["article", "image", "video", "audio"] as const) {
    const fields = { ...suggested[module] };
    for (const [key, value] of Object.entries(own[module] ?? {})) {
      if (value != null) Object.assign(fields, { [key]: value });
    }
    if (Object.keys(fields).length) Object.assign(result, { [module]: fields });
  }
  return JSON.parse(JSON.stringify(result)) as AccountContentDefaults;
}

/** 无账号或平台建议时返回 null，由真实消费者决定系统规格。 */
export function contentDefaultSource(
  snapshot: AccountProfileSnapshot | null,
  module: keyof AccountContentDefaults,
  field: string,
): "account" | "platform" | null {
  const own = accountContentDefaults(snapshot)[module] as Record<string, unknown> | undefined;
  const suggested = snapshot?.platformContentDefaults?.[module] as Record<string, unknown> | undefined;
  return own?.[field] != null ? "account" : suggested?.[field] != null ? "platform" : null;
}
