import type { AdminChannel, AdminChannelRepair } from '../api';

/** 三种业务用途直接映射现有能力字段，不新增渠道类型或存储字段。 */
export const channelCapabilityOptions = [
  { label: '热榜渠道', value: 'hotlist' },
  { label: '订阅渠道', value: 'subscription' },
  { label: '双能力渠道', value: 'dual' },
];

export function channelCapability(
  channel: Pick<AdminChannel, 'hotlistEnabled' | 'subscriptionEnabled'>,
) {
  return channel.hotlistEnabled
    ? channel.subscriptionEnabled
      ? 'dual'
      : 'hotlist'
    : channel.subscriptionEnabled
      ? 'subscription'
      : '';
}

export function channelCapabilityLabel(
  channel: Pick<AdminChannel, 'hotlistEnabled' | 'subscriptionEnabled'>,
) {
  return (
    channelCapabilityOptions.find(
      (option) => option.value === channelCapability(channel),
    )?.label || '未启用'
  );
}

export function channelSubscriptionLabel(
  channel: Pick<AdminChannel, 'hotlistEnabled' | 'subscriptionEnabled'>,
) {
  return channel.hotlistEnabled
    ? channel.subscriptionEnabled
      ? '允许新订阅与收藏'
      : '允许新收藏'
    : '允许新订阅';
}

export const channelHelp = {
  capability:
    '热榜渠道：用于前台热榜，不提供新订阅。订阅渠道：只能订阅，不进入热榜。双能力渠道：同时用于热榜和订阅。用途可修改，不改变来源地址和采集方式；目录是否显示单独设置。私有渠道仅支持订阅，不进入公共热榜。',
  createCapability:
    'RSS 地址、OPML 导入、HTML 转 RSS 默认创建订阅渠道。创建后可在编辑中调整公共渠道用途；用途不改变来源原始数据，不会生成来源未提供的热度。',
  platform:
    '决定前台发现目录中的平台归类。不改变渠道所属工作区，也不会把用户私有渠道公开。',
  type: '决定前台发现目录的内容分类和新订阅的默认阅读方式。用户已设置的个人分类不会被覆盖。',
  lifecycle:
    '这是运营启停设置，不是健康状态。启用后按更新方式采集，等待订阅或仅手动更新不算异常；暂停保留已有内容、订阅和故障记录；停用后不能订阅或阅读。待启用、系统受限和停用渠道通过一键检查修复验证后启用，不能手工标记为正常。',
  templateLifecycle:
    '模板不直接采集。暂停是模板的正常待使用状态；停用后不能从发现目录创建新渠道，不影响已生成渠道的独立设置。',
  subscriptionCatalog:
    '控制前台订阅发现目录的入口。隐藏不会删除已有订阅或内容，也不会停止采集；内容使用限制和渠道状态仍会决定是否实际展示。',
  hotlistCatalog:
    '控制前台热榜目录的入口。隐藏不等于停采，已有收藏和内容保留；渠道或平台受限时不会因开启此项而强制展示。',
  followable:
    '控制用户能否新订阅该渠道或新收藏其热榜，不取消已有关系。关闭目录显示并不等于禁止新订阅；状态、来源配置和内容使用限制仍需满足要求。',
  policy:
    '订阅后更新：有有效订阅才自动采集。持续更新：无人订阅也采集。仅手动更新：只由管理员发起。热榜必须持续更新。',
  interval:
    '正常情况下两次自动采集的目标间隔，最少 60 秒。限流、失败退避和系统负载可能延后；修改后重新安排到期时间。仅手动更新时不生效。',
  priority:
    '自动采集资源紧张时，同类候选渠道中数值越小越优先，默认 100。热榜不大于 20 时也会进入重点采集组。不改变前台热点排序，也不保证立即执行。',
  sort: '前台订阅发现目录中，同一可用性分组内数值越小越靠前，默认 0。热门排序先比较订阅人数，再比较此值；不改变用户自己的排序。热榜渠道还用于平台内同组排序。',
  compliance:
    '内容使用限制，不是运行健康状态。正常使用：允许采集和新增订阅；待审核或限制新增：停止自动采集和新增订阅，已有内容仍可读；禁止使用：同时禁止已有内容阅读。',
  heat: '参与该渠道热点的热度计算，范围 0.1 到 1。调整后会重算关联热点；它不是置顶分，不保证某条热点固定排在前面。',
  primary:
    '设为平台的默认主榜，用于平台热榜入口及重点采集安排。同一平台只能有一个主热榜。',
  source:
    '本渠道实际采集的来源。修改后会验证内容并重置采集游标，不删除历史内容。模板实例地址由参数生成，不能直接更换。',
} as const;

export const channelContentUseOptions = [
  { label: '正常使用', value: 'allowed' },
  { label: '待审核', value: 'review' },
  { label: '限制新增', value: 'restricted' },
  { label: '禁止使用', value: 'blocked' },
];

export const channelUpdateOptions = [
  { label: '订阅后更新', value: 'on_follow' },
  { label: '持续更新', value: 'always' },
  { label: '仅手动更新', value: 'manual' },
];

export function repairActionLabel(action: string) {
  return action === 'validate_enable'
    ? '检查修复并启用'
    : action === 'verify_recovery'
      ? 'IT 处理后验证'
      : action === 'validate'
        ? '来源检查'
        : '检查修复';
}

export function repairStatusLabel(status?: string) {
  return (
    (
      {
        queued: '等待检查',
        running: '检查中',
        completed: '检查通过',
        succeeded: '检查通过',
        failed: '检查未通过',
        timeout: '检查超时',
        canceled: '已取消',
        cancelled: '已取消',
        unavailable: '结果不可用',
      } as Record<string, string>
    )[status || ''] || '等待结果'
  );
}

/** 只补充结果标签未表达的事实，不用当前渠道状态推断历史结果。 */
export function repairResultNote(record: AdminChannelRepair) {
  if (['queued', 'running'].includes(record.status))
    return record.cancelRequested ? '已申请取消，等待确认。' : '';
  if (record.status === 'unavailable') return '仅保留发起记录。';
  if (['completed', 'succeeded'].includes(record.status)) {
    if (record.action === 'validate')
      return `${record.validationItemCount == null ? '' : `解析到 ${record.validationItemCount} 条内容。`}仅验证来源，未采集入库或变更启停设置。`;
    if (record.action === 'validate_enable')
      return record.enabled === true
        ? '已执行启用。'
        : record.enabled === false
          ? '本次未执行启用。'
          : '执行记录未提供启用结果。';
  }
  if (record.status === 'failed' && !record.jobId)
    return '检查未能开始，未产生验证结果。';
  return '';
}
