import type { AdminRun } from '../api';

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
  unavailable: '暂不可用',
  not_available: '暂无数据',
  suppressed: '暂不展示',
  text: '纯文本',
  markdown: 'Markdown 文本',
  estimated: '估算',
  mixed: '综合计算',
  degraded: '服务降级',
  healthy: '正常',
  unhealthy: '异常',
  fault: '异常',
  burst: '快速上升',
  high: '高',
  medium: '中',
  low: '低',
  critical: '严重',
  warning: '警告',
  info: '提示',
  platform: '平台',
  channel: '渠道',
  true: '是',
  false: '否',
  created: '已创建',
  existing: '已存在',
  duplicate: '重复来源',
  reused: '复用已有来源',
  legacy_embedded: '已保存',
  set_catalog_visible: '调整目录展示',
  set_followable: '调整订阅与收藏',
  pause_collect: '暂停自动采集',
  resume_collect: '恢复自动采集',
  recover_channels: '批量恢复渠道',
  change_platform: '调整所属平台',
  change_capability: '调整渠道用途',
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
  foreign: '国外',
  international: '国际',
  global: '全球',
  und: '未指定',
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
  recovery_exhausted: '自愈结束，待运营修复',
  recovery_requires_it: '修复未完成，需 IT 检查',
  compliance_blocked: '合规阻断',
  config_not_ready: '配置未就绪',
  config_incomplete: '配置不完整',
  config_invalid: '配置无效',
  compliance_review: '合规待审核',
  compliance_restricted: '合规受限',
  lifecycle_candidate: '渠道尚未激活',
  lifecycle_paused: '渠道已暂停',
  lifecycle_restricted: '渠道运行受限',
  lifecycle_disabled: '渠道已停用',
  template_not_collectable: '模板不参与采集',
  entry_not_executable: '非可执行渠道',
  entry_not_subscribable: '不支持关注',
  collect_mode_unsupported: '不支持的采集方式',
  hotlist_capability_disabled: '热榜能力未启用',
  subscription_capability_disabled: '订阅能力未启用',
  hotlist_catalog_hidden: '热榜目录已隐藏',
  subscription_catalog_hidden: '订阅目录已隐藏',
  follow_disabled: '新关注已关闭',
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
  observed: '已观测',
  off_board: '已下榜',
  stale: '陈旧',
  expired: '已过期',
  deleted: '已删除',
  retracted: '已撤回',
  rising: '上升',
  falling: '下降',
  stable: '平稳',
  new: '新出现',
  scheduled: '定时采集',
  schedule: '定时采集',
  first_follow: '首次订阅',
  retry: '重试采集',
  websub: 'WebSub 推送',
  not_configured: '未配置',
  not_required: '无需配置',
  configured_redacted: '已配置',
  source_metric: '根据来源热度计算',
  rank_fallback: '根据来源排名估算',
  channel_rank_and_source_metric: '综合来源排名与热度计算',
  channel_rank_fallback: '根据来源排名估算',
  off_board_decay: '下榜后逐步降低热度',
  present_in_collect_record: '本次采集包含该内容',
  missing_from_authoritative_snapshot: '本次完整榜单未包含该内容',
  tracking_lifecycle_ended: '内容跟踪周期已结束',
  explicit_source_deleted: '来源已删除内容',
  explicit_source_retracted: '来源已撤回内容',
  explicit_source_expired: '来源已标记内容过期',
  explicit_source_lifecycle: '根据来源的内容状态更新',
  no_executable_hotlist_source: '暂无可用的热榜来源',
  partial_collect_failure: '部分内容采集失败',
  fetch_failed: '来源获取失败',
  collect_skipped: '本次未执行采集',
  job_cancel_requested: '已申请取消采集',
  collect_canceled: '采集已取消',
  evidence_not_retained: '未留存原始证据',
  evidence_expired: '证据已过保留期',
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

export const platformAccessRegionOptions = [
  { label: '国内平台', value: 'domestic' },
  { label: '国外平台', value: 'foreign' },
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
  { label: '启用', value: 'active' },
  { label: '暂停', value: 'paused' },
  { label: '停用', value: 'disabled' },
];

export function labelOf(value: unknown, fallback = '未知') {
  const key = String(value ?? '').trim();
  return Object.hasOwn(adminStatusLabel, key)
    ? adminStatusLabel[key]!
    : /[\u3400-\u9fff]/u.test(key)
      ? key
      : fallback;
}

/** 仅用于系统字段，不改写原始标题、正文或诊断载荷。 */
export function formatAdminText(value: unknown, fallback = '未提供') {
  if (typeof value !== 'string' && typeof value !== 'number') return fallback;
  const text = String(value).trim();
  return !text ||
    /^(?:none|null|undefined|undefind|unknown|nan|unavailable|not_available)$/i.test(
      text,
    )
    ? fallback
    : text;
}

/** 缺失原始指标时数据库会保存 unavailable 和占位 0，不代表来源真实热度为零。 */
export function formatAdminRawHeat(text: unknown, value: unknown) {
  if (/^(?:unavailable|not_available)$/i.test(String(text ?? '').trim())) {
    return '来源未提供';
  }
  return formatAdminText(text, '') || formatAdminText(value, '来源未提供');
}

/** 业务原因码转为说明；真实诊断错误码仍在技术排查中保留。 */
export function formatAdminReason(value: unknown, fallback = '未提供') {
  const text = formatAdminText(value, '');
  return !text
    ? fallback
    : Object.hasOwn(adminStatusLabel, text)
      ? adminStatusLabel[text]!
      : /^[a-z\d_.:-]+$/i.test(text)
        ? fallback
        : text;
}

export function runResultNote(
  run: Pick<AdminRun, 'errorMessage' | 'statusReason'>,
  fallback = '',
) {
  return (
    formatAdminReason(run.errorMessage, '') ||
    formatAdminReason(run.statusReason, fallback)
  );
}

const EXPLICIT_TIME_ZONE_PATTERN = /(?:Z|[+-]\d{2}:?\d{2})$/i;

/**
 * 解析后台以 UTC 保存并通过 LocalDateTime 返回的时间。
 *
 * 后端无时区字符串按 UTC 解释；已携带 Z 或偏移量的时间保留原始时区语义。
 */
export function parseAdminTime(value: unknown) {
  const text = formatAdminText(value, '');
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
  if (!date) return '未记录';
  const pad = (number: number) => String(number).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(
    date.getMinutes(),
  )}`;
}

export function formatCount(value: unknown) {
  const text = formatAdminText(value, '');
  if (!text || !Number.isFinite(Number(text))) return '未知';
  return new Intl.NumberFormat('zh-CN').format(Number(text));
}
