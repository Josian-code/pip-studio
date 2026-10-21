import { getPipAssetUrl } from '#/lib/pip-entry';

/** 内置平台复用已有品牌资源；用户维护的 Logo 优先。 */
const BUILTIN_PLATFORM_LOGOS: Record<string, string> = {
  wechat_mp: 'assets/images/platform-logos/微信公众号.png',
  douyin: 'assets/images/platform-logos/抖音.png',
  xiaohongshu: 'assets/images/platform-logos/小红书.png',
  kuaishou: 'assets/images/platform-logos/快手.png',
  bilibili: 'assets/images/platform-logos/哔哩哔哩.png',
  wechat_channels: 'assets/images/platform-logos/视频号.png',
  tiktok: 'assets/images/platform-logos/TikTok.png',
  youtube: 'assets/images/platform-logos/YouTube.png',
  facebook: 'assets/images/platform-logos/Facebook.png',
  instagram: 'assets/images/platform-logos/Instagram.png',
  threads: 'assets/images/platform-logos/catalog/threads.net-b21d0b295038.ico',
  x: 'assets/images/platform-logos/catalog/x.com-7f7ed12dfe7a.png',
  pinterest: 'assets/images/platform-logos/catalog/pinterest.com-ff5effacb4d4.png',
  linkedin: 'assets/images/platform-logos/catalog/linkedin.com-68c1e55b7e75.png',
};


/** 复用同源资源入口；只有明确公开的静态路径可补部署前缀，存储 key 不冒充 URL。 */
export function resolveSocialPlatformLogoUrl(
  value: null | string | undefined,
  adminBaseUrl: string,
  platformKey?: string,
): string | undefined {
  const source = String(value || '').trim() || BUILTIN_PLATFORM_LOGOS[platformKey || ''] || '';
  if (!source) return undefined;
  if (/^(?:https?:\/\/|\/)/i.test(source) || source.startsWith('assets/images/'))
    return getPipAssetUrl(source, adminBaseUrl);
  if (source.startsWith('platform-logos/'))
    return getPipAssetUrl(`assets/images/${source}`, adminBaseUrl);
  return undefined;
}
