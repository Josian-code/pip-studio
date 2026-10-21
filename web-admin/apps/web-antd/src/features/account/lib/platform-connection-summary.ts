import type { PlatformConnectionConfig, PlatformConnectionMethod } from '../api/social-platform.api';

/** 列表使用稳定的短名称；方法描述、授权状态与部署说明留在详情。 */
const LABELS: Record<PlatformConnectionMethod['type'], string> = {
  appCredentials: '应用凭据', token: 'API / Token', oauth: 'OAuth',
  qrcode: '扫码', localSession: '本地登录', none: '手动',
};
export function platformConnectionLabels(config?: PlatformConnectionConfig | null): string[] {
  return [...new Set((config?.methods || []).map(method => LABELS[method.type] || '其他'))];
}
