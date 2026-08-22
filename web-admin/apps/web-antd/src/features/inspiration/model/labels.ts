export const adminStatusLabel: Record<string, string> = {
  active: '正常',
  paused: '已暂停',
  restricted: '受限',
  disabled: '已停用',
  candidate: '候选',
  ready: '就绪',
  incomplete: '配置不完整',
  invalid: '配置无效',
  allowed: '合规允许',
  review: '待审核',
  blocked: '已阻断',
  normal: '正常',
  success: '成功',
  succeeded: '成功',
  partial_failed: '部分失败',
  failed: '失败',
  timeout: '超时',
  empty: '空结果',
  running: '运行中',
  queued: '排队中',
  completed: '已完成',
  canceled: '已取消',
  cancelled: '已取消',
  pending: '等待结果',
  missing: '结果缺失',
  partial: '部分完成',
  conflict: '版本冲突',
  skipped: '已跳过',
  approved: '已批准',
  awaitingConfirmation: '待确认',
  executable_channel: '可执行渠道',
  route_template: '路由模板',
  bridge_template: '桥接模板',
  account_template: '账号模板',
  system: '系统',
  workspace: '工作区',
  hot_list: '热榜',
  feed: '信息流',
  rss: 'RSS',
  json: 'JSON',
  html: 'HTML',
  adapter: 'Adapter',
  social: '社交媒体',
  media: '媒体',
  search: '搜索',
  community: '社区',
  blog: '博客',
  organization: '机构',
  other: '其他',
  domestic: '国内',
  international: '国际',
  global: '全球',
  und: '未指定',
  none: '无需认证',
  api_key: 'API Key',
  bearer_token: 'Bearer Token',
  basic: 'Basic',
  cookie: 'Cookie',
  preflight_cookie: '预检 Cookie',
  manual_cookie: '手动 Cookie',
  oauth2: 'OAuth 2',
  custom: '自定义',
  always: '持续采集',
  on_follow: '订阅后采集',
  manual: '手动采集',
  article: '文章',
  image: '图片',
  audio: '音频',
  video: '视频',
  collection_failed: '采集失败',
  collection_overdue: '采集超期',
  no_snapshot: '缺少权威快照',
  manual_required: '需要人工处理',
  compliance_blocked: '合规阻断',
  config_not_ready: '配置未就绪',
  lifecycle_blocked: '生命周期阻断',
  no_channels: '平台缺少渠道',
  hotlist_only: '仅热榜',
  subscription_only: '仅订阅',
  dual: '双能力',
  executable: '可执行渠道',
  template: '参数模板',
  brand_logo: '品牌 Logo',
  placeholder_logo: '占位图',
  missing_logo: '缺少 Logo',
  unavailable_logo: 'Logo 不可用',
};

export const platformTypeOptions = [
  { label: '社交媒体', value: 'social' },
  { label: '媒体', value: 'media' },
  { label: '搜索', value: 'search' },
  { label: '社区', value: 'community' },
  { label: '博客', value: 'blog' },
  { label: '机构', value: 'organization' },
  { label: '其他', value: 'other' },
];

export const regionOptions = [
  { label: '全球', value: 'global' },
  { label: '国内', value: 'domestic' },
  { label: '国际', value: 'international' },
];

export const platformLifecycleOptions = [
  { label: '正常', value: 'active' },
  { label: '已暂停', value: 'paused' },
  { label: '受限', value: 'restricted' },
  { label: '已停用', value: 'disabled' },
];

export const inspirationTypeOptions = [
  { label: '文章', value: 'article' },
  { label: '社交媒体', value: 'social' },
  { label: '图片', value: 'image' },
  { label: '音频', value: 'audio' },
  { label: '视频', value: 'video' },
];

export const sourceKindOptions = [
  { label: 'RSS', value: 'rss' },
  { label: 'JSON', value: 'json' },
  { label: 'HTML', value: 'html' },
  { label: '自定义', value: 'custom' },
];

export const collectModeOptions = [
  { label: 'RSS', value: 'rss' },
  { label: 'JSON', value: 'json' },
  { label: 'HTML', value: 'html' },
  { label: 'Adapter', value: 'adapter' },
];

export const entryTypeOptions = [
  { label: '可执行渠道', value: 'executable_channel' },
  { label: '路由模板', value: 'route_template' },
  { label: '桥接模板', value: 'bridge_template' },
  { label: '账号模板', value: 'account_template' },
];

export const collectPolicyOptions = [
  { label: '持续采集', value: 'always' },
  { label: '订阅后采集', value: 'on_follow' },
  { label: '手动采集', value: 'manual' },
];

export const authModeOptions = [
  { label: '无需认证', value: 'none' },
  { label: 'API Key', value: 'api_key' },
  { label: 'Bearer Token', value: 'bearer_token' },
  { label: 'Basic', value: 'basic' },
  { label: 'Cookie', value: 'cookie' },
  { label: '预检 Cookie', value: 'preflight_cookie' },
  { label: '手动 Cookie', value: 'manual_cookie' },
  { label: 'OAuth 2', value: 'oauth2' },
  { label: '自定义', value: 'custom' },
];

export const complianceStatusOptions = [
  { label: '合规允许', value: 'allowed' },
  { label: '待审核', value: 'review' },
  { label: '受限', value: 'restricted' },
  { label: '已阻断', value: 'blocked' },
];

export const channelLifecycleOptions = [
  { label: '候选', value: 'candidate' },
  { label: '正常', value: 'active' },
  { label: '已暂停', value: 'paused' },
  { label: '受限', value: 'restricted' },
  { label: '已停用', value: 'disabled' },
];

export function labelOf(value: unknown, fallback = '未知') {
  const key = String(value || '').trim();
  return adminStatusLabel[key] || (key ? key : fallback);
}

const EXPLICIT_TIME_ZONE_PATTERN = /(?:Z|[+-]\d{2}:?\d{2})$/i;

/**
 * 解析后台以 UTC 保存并通过 LocalDateTime 返回的时间。
 *
 * 后端无时区字符串按 UTC 解释；已携带 Z 或偏移量的时间保留原始时区语义。
 */
export function parseAdminTime(value: unknown) {
  const text = String(value || '').trim();
  if (!text) return null;
  const isoText = text.includes('T') ? text : text.replace(' ', 'T');
  const date = new Date(
    EXPLICIT_TIME_ZONE_PATTERN.test(isoText) ? isoText : `${isoText}Z`,
  );
  return Number.isNaN(date.getTime()) ? null : date;
}

/**
 * 计算采集趋势时间桶的结束时间。
 */
export function adminTrendBucketEnd(value: unknown, range: '24h' | '7d') {
  const date = parseAdminTime(value);
  if (!date) return null;
  const bucketMillis = range === '7d' ? 21_600_000 : 1_800_000;
  return new Date(date.getTime() + bucketMillis);
}

export function formatAdminTime(value: unknown) {
  if (!value) return '未记录';
  const date = parseAdminTime(value);
  if (!date) return String(value).replace('T', ' ').slice(0, 19);
  const pad = (number: number) => String(number).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(
    date.getMinutes(),
  )}`;
}

export function formatCount(value: unknown) {
  if (value === null || value === undefined || value === '') return '未知';
  return new Intl.NumberFormat('zh-CN').format(Number(value) || 0);
}
