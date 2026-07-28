/**
 * 清理组件库透传 props 中的 undefined，适配 exactOptionalPropertyTypes。
 */
export function withoutUndefinedProps(source: Record<string, unknown>) {
  return Object.fromEntries(Object.entries(source).filter(([, value]) => value !== undefined));
}
