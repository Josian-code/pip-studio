import type { TemplateComponentLike, TemplateSlotOverrides } from "../types/templateComponentTypes";

type TemplateComponentRecord = Record<string, unknown>;

function isRecord(value: unknown): value is TemplateComponentRecord {
  return Boolean(value && typeof value === "object");
}

function firstField(source: unknown, ...keys: string[]): unknown {
  const record = isRecord(source) ? source : {};
  for (const key of keys) {
    const value = record[key];
    if (value !== undefined && value !== null && String(value).trim() !== "") return value;
  }
  return undefined;
}

export function templateComponentId(component: TemplateComponentLike | null | undefined): string {
  return String(firstField(component, "componentId", "component_id", "id") || "").trim();
}

export function templateComponentName(component: TemplateComponentLike | null | undefined): string {
  return String(firstField(component, "componentName", "component_name", "name") || "").trim();
}

export function templateComponentOriginValue(component: TemplateComponentLike | null | undefined): string {
  return String(firstField(component, "componentOrigin", "component_origin") || "").trim();
}

export function templateComponentType(component: TemplateComponentLike | null | undefined): string {
  return String(firstField(component, "componentType", "component_type", "type") || "").trim();
}

export function templateComponentMockData(component: TemplateComponentLike | null | undefined): TemplateSlotOverrides {
  const value = firstField(component, "mockData", "mock_data");
  return isRecord(value) ? (value as TemplateSlotOverrides) : {};
}

export function templateComponentNormalizedHtml(component: TemplateComponentLike | null | undefined): string {
  return String(firstField(component, "normalizedHtml", "normalized_html") || "").trim();
}

export function templateComponentRawHtml(component: TemplateComponentLike | null | undefined): string {
  return String(firstField(component, "rawHtml", "raw_html") || "").trim();
}

export function templateComponentWechatSafeHtml(component: TemplateComponentLike | null | undefined): string {
  return String(firstField(component, "wechatSafeHtml", "wechat_safe_html") || "").trim();
}

export function normalizeTemplateComponentForRuntime(
  component: TemplateComponentLike | null | undefined
): TemplateComponentLike {
  const record = isRecord(component) ? component : {};
  const componentId = templateComponentId(record);
  const componentName = templateComponentName(record);
  const componentOrigin = templateComponentOriginValue(record);
  const componentType = templateComponentType(record);
  const mockData = templateComponentMockData(record);
  const normalizedHtml = templateComponentNormalizedHtml(record);
  const rawHtml = templateComponentRawHtml(record);
  const wechatSafeHtml = templateComponentWechatSafeHtml(record);

  return {
    ...record,
    ...(componentId ? { componentId } : {}),
    ...(componentName ? { componentName } : {}),
    ...(componentOrigin ? { componentOrigin } : {}),
    ...(componentType ? { componentType } : {}),
    ...(Object.keys(mockData).length ? { mockData } : {}),
    ...(normalizedHtml ? { normalizedHtml } : {}),
    ...(rawHtml ? { rawHtml } : {}),
    ...(wechatSafeHtml ? { wechatSafeHtml } : {}),
  };
}
