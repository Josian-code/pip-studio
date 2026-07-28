export interface TemplateComponentRecord {
  [key: string]: unknown;
}

export interface TemplateSlotOverrides {
  [key: string]: unknown;
}

export interface TemplateComponentLike extends TemplateComponentRecord {
  component_id?: unknown | undefined;
  component_name?: unknown | undefined;
  component_origin?: unknown | undefined;
  component_type?: unknown | undefined;
  componentId?: unknown | undefined;
  componentName?: unknown | undefined;
  componentOrigin?: unknown | undefined;
  componentType?: unknown | undefined;
  mockData?: TemplateSlotOverrides | null | undefined;
  mock_data?: TemplateSlotOverrides | null | undefined;
  normalizedHtml?: unknown | undefined;
  normalized_html?: unknown | undefined;
  rawHtml?: unknown | undefined;
  raw_html?: unknown | undefined;
  slots?: TemplateSlotOverrides | null | undefined;
  wechatSafeHtml?: unknown | undefined;
  wechat_safe_html?: unknown | undefined;
}
