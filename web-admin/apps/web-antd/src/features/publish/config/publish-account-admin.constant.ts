export const ADMIN_ACCOUNT_PUBLISH_PAGE_SIZE = 20;

/** 仅 public 代表有正式平台公开回执，草稿或投递完成不能推断公开。 */
export const ACCOUNT_PUBLISH_DELIVERY_LABELS: Record<string, string> = {
  prepared: '已准备',
  pending: '待投递',
  running: '投递中',
  draftSaved: '已存草稿',
  accepted: '平台已受理',
  underReview: '平台审核中',
  public: '已公开',
  failed: '投递失败',
  unknown: '结果未知',
  handedOff: '已接力',
  exported: '已导出',
  rejected: '平台已拒绝',
  withdrawn: '平台已撤回',
  handoffReady: '待接力',
  needsAttention: '需处理',
  effectConfirmed: '已人工确认产生效果',
  noEffectConfirmed: '已人工确认无效果',
  canceled: '已取消',
};
export const ACCOUNT_PUBLISH_CONTENT_LABELS: Record<string, string> = {
  stickerPost: '图片',
  article: '图文',
  image: '图片',
  video: '视频',
  audio: '音频',
};
export const ACCOUNT_PUBLISH_ACTION_LABELS: Record<string, string> = {
  createDraft: '保存草稿',
  saveDraft: '保存草稿',
  submit: '提交',
  handoff: '接力',
  export: '导出',
};
export function accountPublishDeliveryColor(value: string) {
  if (value === 'public') return 'green';
  if (value === 'failed' || value === 'rejected' || value === 'withdrawn')
    return 'red';
  if (value === 'unknown' || value === 'needsAttention') return 'orange';
  if (
    value === 'running' ||
    value === 'accepted' ||
    value === 'underReview' ||
    value === 'draftSaved'
  )
    return 'blue';
  return 'default';
}

/** 与前台创作入口一致，仅映射后端原冻结事实，不按平台猜测模式。 */
export const ACCOUNT_CREATION_MODE_LABELS: Record<string, string> = {
  social: '社交媒体',
  general: '通用创作',
};
export const ACCOUNT_CREATION_METHOD_LABELS: Record<string, string> = {
  inspiration: '灵感创作',
  replica: '爆款复刻',
  material: '内容创作',
  independent: '独立创作',
};
