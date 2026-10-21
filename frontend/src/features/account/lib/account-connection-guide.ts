import type { AccountConnectionMethod } from '../api/account-connection-parameters.api';

const names: Record<AccountConnectionMethod['type'], string> = {
  appCredentials: '填写 AppID / Secret', token: '填写 Token / API Key',
  oauth: '前往平台授权', qrcode: '扫码登录', localSession: '浏览器登录', none: '暂不连接',
};

/** 历史技术名称使用简短标签；管理员的简洁自定义名称仍保留。 */
export function accountConnectionMethodLabel(method: AccountConnectionMethod) {
  const name = method.displayName?.trim();
  return name && name.length <= 24 && !/对接参数|待接入|本地登录连接|应用凭据/.test(name) ? name : names[method.type];
}

export function accountConnectionHelpUrl(value?: string | null) {
  try {
    const url = new URL(value || '');
    return ['http:', 'https:'].includes(url.protocol) && !url.username && !url.password ? url.href : '';
  } catch { return ''; }
}

/** 未配置指引的历史账号仍有清晰下一步；不根据元数据伪造扫码或授权动作。 */
export function accountConnectionGuide(method: AccountConnectionMethod) {
  if (method.guide) return method.guide;
  if (method.strategyKey === 'wechat_app_secret') return {
    steps: ['登录微信开发者平台，选择要连接的公众号。', '准备公众号的 AppID 和 AppSecret，按下方提示填写。', '保存后检查连接；如提示 IP 白名单问题，请联系管理员确认服务器出口 IP。'],
    helpUrl: 'https://developers.weixin.qq.com/platform',
  };
  const steps: Record<AccountConnectionMethod['type'], string[]> = {
    appCredentials: ['打开该平台的开发者控制台，找到此账号对应的应用信息。', '在当前页填写应用 ID 和 Secret，完成后保存。'],
    token: ['在平台的账号或开发者设置中获取访问密钥。', '在当前页填写 Token 或 API Key，完成后保存。'],
    oauth: ['接入完成后，前往平台登录并确认授权。', '返回后自动读取账号信息，无需手动复制 Token。'],
    qrcode: ['接入完成后，使用平台 App 扫码并确认登录。', '登录成功后自动读取账号信息。'],
    localSession: ['接入完成后，在打开的平台登录窗口中登录自己的账号。', '登录状态由连接程序保存，无需手动复制 Cookie。'],
    none: ['先完善账号画像和创作偏好，需要发送作品时再连接平台。'],
  };
  return { steps: steps[method.type], helpUrl: null };
}
