import type { PlatformConnectionMethod } from '../api/social-platform.api';

/** 连接元数据的服务端数量与长度限制。 */
export const PLATFORM_CONNECTION_LIMITS = {
  methods: 8,
  fields: 16,
  options: 50,
  key: 64,
  label: 128,
  description: 1000,
  fieldValue: 4096,
  optionValue: 255,
} as const;

/** 授权方式与交付通道分开；这里只描述账号连接所需信息。 */
export const PLATFORM_CONNECTION_METHOD_OPTIONS: {
  label: string;
  value: PlatformConnectionMethod['type'];
}[] = [
  { label: '填写 AppID / Secret', value: 'appCredentials' },
  { label: '填写 Token / API Key', value: 'token' },
  { label: '前往平台授权', value: 'oauth' },
  { label: '扫码登录', value: 'qrcode' },
  { label: '浏览器登录', value: 'localSession' },
  { label: '暂不连接', value: 'none' },
];

/** 输入控件只选择参数形状，不接收凭据正文。 */
export const PLATFORM_CONNECTION_FIELD_OPTIONS = [
  { label: '文本', value: 'text' },
  { label: '密钥 / 密码', value: 'password' },
  { label: '下拉选择', value: 'select' },
] as const;

/** 创建参数时的安全长度建议，可在服务端约束内编辑。 */
export const PLATFORM_CONNECTION_TEXT_LENGTH = 255;

/** 参数键是有限元数据标识，不能是脚本或路径。 */
export const PLATFORM_CONNECTION_FIELD_KEY = /^[a-zA-Z][a-zA-Z0-9_]{0,63}$/;

/** 策略键仅引用已声明的连接协议实现。 */
export const PLATFORM_CONNECTION_STRATEGY_KEY = /^[a-z][a-z0-9_.-]{1,63}$/;
