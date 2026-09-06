/**
 * 当前前端包使用的后端服务前缀。开发代理、生产网关和 request 配置共用这一份列表。
 */
export const API_PROXY_PREFIXES = [
  "/account",
  "/agent",
  "/ai",
  "/audit",
  "/billing",
  "/content",
  "/execution",
  "/file",
  "/inspiration",
  "/material",
  "/notification",
  "/operation",
  "/publish",
  "/settings/payload",
  "/tool",
  "/user",
  "/workspace",
  "/admin",
] as const;
