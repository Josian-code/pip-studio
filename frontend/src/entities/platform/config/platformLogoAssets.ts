import { buildPublicAssetUrl } from "@/shared/config";

/**
 * 返回平台 logo 的公开静态资源 URL。平台 logo 源文件统一放在 frontend/public/platform-logos。
 */
export function platformLogoUrl(filename: string | undefined) {
  if (!filename) return "";
  return buildPublicAssetUrl(`assets/images/platform-logos/${filename}`);
}

/**
 * 返回平台 logo 请求失败时使用的本地默认图标。
 */
export function platformDefaultLogoUrl() {
  return platformLogoUrl("platform-default.svg");
}

/**
 * 将数据库中的平台 Logo 来源解析为当前部署可访问的地址。
 *
 * 数据库可以保存官网地址、对象存储地址或随前端发布的相对静态资源路径；
 * 这里不拼接部署域名，统一交给当前前端的 base URL 处理。
 */
export function resolvePlatformLogoUrl(value: unknown): string {
  const raw = String(value ?? "").trim();
  if (!raw) return "";
  if (/^(?:https?:|data:|blob:|\/\/)/i.test(raw)) return raw;
  if (raw.startsWith("/")) return raw;
  if (raw.startsWith("assets/")) return buildPublicAssetUrl(raw);
  if (raw.startsWith("platform-logos/")) {
    return buildPublicAssetUrl(`assets/images/${raw}`);
  }
  return platformLogoUrl(raw);
}

/** 旧目录将默认占位图存作 Logo，头像应继续查找频道或平台的真实图片。 */
export function resolveAvatarLogoUrl(value: unknown): string {
  const url = resolvePlatformLogoUrl(value);
  return /(?:^|\/)platform-default\.svg(?:[?#]|$)/i.test(url) ? "" : url;
}
