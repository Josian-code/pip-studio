import type { AdminChannel, AdminRun } from '../api';
import { formatAdminText, parseAdminTime } from './labels';

export const recoveryStates = [
  { value: 'self_healing', label: '自动自愈中', color: 'blue' },
  { value: 'pending_operator', label: '待运营修复', color: 'orange' },
  { value: 'repairing', label: '修复中', color: 'processing' },
  { value: 'pending_it', label: '待 IT 处理', color: 'red' },
  { value: 'observing', label: '恢复观察中', color: 'cyan' },
];

export function recoveryState(value?: string | null) {
  return (
    recoveryStates.find((state) => state.value === value) || {
      value: value || '',
      label: value === 'healthy' ? '正常' : '未评估',
      color: value === 'healthy' ? 'green' : 'default',
    }
  );
}

export const channelOperationStates = [
  { value: 'normal', label: '正常', color: 'green' },
  { value: 'abnormal', label: '异常', color: 'red' },
  { value: 'paused', label: '已暂停', color: 'orange' },
  { value: 'disabled', label: '已停用', color: 'default' },
  { value: 'candidate', label: '待启用', color: 'default' },
];

/** 列表只呈现一个主要状态，具体阻断条件仍由服务端判定。 */
export function channelOperationState(channel: AdminChannel) {
  const value = channelOperationKey(channel);
  return channelOperationStates.find((state) => state.value === value)!;
}

function channelOperationKey(channel: AdminChannel): string {
  if (channel.lifecycleStatus === 'disabled') return 'disabled';
  if (channel.lifecycleStatus === 'candidate') return 'candidate';
  const executable = channel.entryType === 'executable_channel';
  if (executable && channel.lifecycleStatus === 'paused') return 'paused';
  if (
    (!executable &&
      !['route_template', 'account_template', 'bridge_template'].includes(
        channel.entryType || '',
      )) ||
    !['active', 'paused'].includes(channel.lifecycleStatus || '') ||
    channel.complianceStatus !== 'allowed' ||
    channel.configStatus !== 'ready' ||
    channel.credentialStatus === 'missing' ||
    channel.manualRequired
  )
    return 'abnormal';
  if (
    executable &&
    (!['', 'healthy', 'observing'].includes(channel.recoveryStatus || '') ||
      ['failed', 'partial_failed', 'timeout'].includes(
        channel.lastRunStatus || '',
      ))
  )
    return 'abnormal';
  return 'normal';
}

/** 故障原因、修复进度、待采集条件属于说明，不再扩充渠道状态。 */
export function channelOperationReason(channel: AdminChannel) {
  const state = channelOperationKey(channel);
  if (state === 'disabled') return '已停止服务，检查通过后才能重新启用。';
  if (state === 'paused')
    return '运营已暂停自动更新，历史内容和订阅保留；暂停不会清除已有故障。';
  if (state === 'candidate')
    return '尚未启用，完成来源配置并检查通过后再启用。';
  if (state === 'abnormal') {
    if (channel.complianceStatus !== 'allowed')
      return '内容使用受限，检查通过并确认后才能恢复服务。';
    if (
      channel.configStatus !== 'ready' ||
      channel.credentialStatus === 'missing'
    )
      return '来源配置或凭据不完整，请先检查来源设置。';
    if (channel.recoveryStatus === 'pending_it')
      return '一键修复仍未恢复，请联系 IT 检查；处理后再验证。';
    if (channel.recoveryStatus === 'repairing')
      return '检查修复正在进行，结果返回前仍按异常处理。';
    if (channel.manualRequired || channel.recoveryStatus === 'pending_operator')
      return '自动恢复未成功，请使用一键检查修复。';
    if (channel.recoveryStatus === 'self_healing')
      return channel.collectPolicy === 'on_follow' && !channel.subscriptionCount
        ? '来源采集失败，等待有效订阅后继续自动重试；也可一键检查修复。'
        : '来源采集失败，系统正在自动重试；也可一键检查修复。';
    return '来源或采集异常，请使用一键检查修复。';
  }
  if (channel.entryType !== 'executable_channel')
    return '模板可使用，用户填写参数后生成独立渠道；模板本身不采集。';
  if (channel.recoveryStatus === 'observing')
    return '已恢复有效采集，系统继续观察；再次失败会重新标记异常。';
  if (channel.collectPolicy === 'manual')
    return '已启用，仅在管理员点击立即采集时更新。';
  if (channel.collectPolicy === 'on_follow' && !channel.subscriptionCount)
    return '已启用，等待用户订阅后自动更新。';
  if (!channel.lastSuccessTime)
    return '已启用，等待首次有效采集；尚无成功记录本身不代表故障。';
  return '已启用，按当前更新方式运行。';
}

/** 停采、手动和无订阅时不将数据库排期误展示为即将执行。 */
export function channelSchedule(channel: AdminChannel) {
  if (channel.entryType !== 'executable_channel') return '模板不采集';
  if (
    channel.manualRequired ||
    channel.lifecycleStatus !== 'active' ||
    channel.complianceStatus !== 'allowed' ||
    channel.configStatus !== 'ready' ||
    channel.credentialStatus === 'missing'
  )
    return '自动采集已停止';
  if (channel.collectPolicy === 'manual') return '仅手动采集';
  if (channel.collectPolicy === 'on_follow' && !channel.subscriptionCount)
    return '等待用户订阅';
  if (channel.collectable === false) return '自动采集已停止';
  return '';
}

/** 基于持久化状态和最近诊断给出运营处置，不根据异常文案猜测或改写配置。 */
export function diagnoseChannel(
  channel: AdminChannel,
  run?: AdminRun,
  validation?: Record<string, unknown>,
) {
  const validatedAt = parseAdminTime(validation?.validatedAt)?.getTime() || 0;
  const latestFact = Math.max(
    ...[
      channel.updateTime,
      channel.lastAttemptTime,
      channel.lastSuccessTime,
    ].map((time) => parseAdminTime(time)?.getTime() || 0),
  );
  if (!validatedAt || validatedAt < latestFact) validation = undefined;
  let evidence: Record<string, unknown> = {};
  try {
    const parsed: unknown = JSON.parse(run?.diagnosticSummary || '{}');
    if (parsed && typeof parsed === 'object' && !Array.isArray(parsed))
      evidence = parsed as Record<string, unknown>;
  } catch {
    /* 无结构化证据时只使用明确状态。 */
  }
  const statusCode = Number(validation?.statusCode ?? evidence.statusCode ?? 0);
  const errorCode = String(
    validation?.errorCode ?? channel.lastErrorCode ?? '',
  );
  const issue =
    statusCode === 401 || statusCode === 403
      ? {
          cause: '来源拒绝访问或需要授权',
          next: '确认来源是否仍公开可用；需要授权时交由技术人员检查受管凭据。',
        }
      : statusCode === 404 || statusCode === 410
        ? {
            cause: '来源地址已失效',
            next: '核对来源官网是否迁移，更新有效地址并预览内容。',
          }
        : statusCode === 429 || errorCode === '14008'
          ? {
              cause: '来源暂时限制访问频率',
              next: '等待来源解除限流；反复发生时调低采集频率。',
            }
          : errorCode === '14004'
            ? {
                cause: '来源内容格式已变化',
                next: '打开来源设置核对解析规则，用真实内容预览确认；不能确定规则时交给技术人员。',
              }
            : errorCode === '14005'
              ? {
                  cause: '没有解析出有效内容',
                  next: '核对来源是否有内容，以及条目、标题和链接是否能正确识别。',
                }
              : errorCode === '14003' || statusCode >= 500
                ? {
                    cause: '来源访问失败',
                    next: '可尝试重新探测；持续失败时检查来源网站或采集服务的网络状态。',
                  }
                : {
                    cause: '采集未通过',
                    next: '使用一键检查修复；仍失败时将排查报告交给 IT。',
                  };
  if (channel.entryType !== 'executable_channel')
    return {
      title: '参数模板，不直接采集',
      description:
        '用户填写参数后生成独立渠道。模板暂停不代表故障，已有实例需分别检查。',
      action: null,
      actionLabel: '',
      automatic: '不适用',
    } as const;
  if (channel.complianceStatus !== 'allowed')
    return {
      title: '合规状态限制服务',
      description:
        '自动采集受限。一键检查修复将在确认后重新采集，检测通过才解除限制。',
      action: 'validate_enable',
      actionLabel: '检测并启用',
      automatic: '未启用自动恢复',
    } as const;
  if (channel.lifecycleStatus === 'disabled')
    return {
      title: '渠道已停用',
      description:
        '自动采集已停止。一键检查修复将在确认后检测并启用，失败保留停用状态。',
      action: 'validate_enable',
      actionLabel: '检测并启用',
      automatic: '已停止',
    } as const;
  if (
    channel.configStatus !== 'ready' ||
    channel.credentialStatus === 'missing'
  )
    return {
      title: '来源配置未就绪',
      description: '补齐当前渠道的来源或受管凭据，内容预览通过后再恢复采集。',
      action: 'edit',
      actionLabel: '检查来源设置',
      automatic: '等待配置修复',
    } as const;
  if (channel.lifecycleStatus === 'paused')
    return {
      title: '运营暂停',
      description:
        '自动采集已暂停。一键检查修复将在确认后检测并恢复更新，保留已有内容和订阅。',
      action: 'validate_enable',
      actionLabel: '检测并启用',
      automatic: '等待运营确认',
    } as const;
  if (
    channel.lifecycleStatus === 'candidate' ||
    (channel.lifecycleStatus === 'restricted' && !channel.manualRequired)
  )
    return {
      title: '渠道尚未上线',
      description:
        '一键检查修复将在确认后检测并启用，保留当前目录可见性和订阅设置。',
      action: 'validate_enable',
      actionLabel: '检测并启用',
      automatic: '未启用',
    } as const;
  if (channel.recoveryStatus === 'repairing')
    return {
      title: '正在修复渠道',
      description: '正在重新请求来源并检查采集结果。',
      action: null,
      actionLabel: '',
      automatic: '正在检查修复',
    } as const;
  if (channel.recoveryStatus === 'pending_it')
    return {
      title: '需要 IT 检查',
      description: `${issue.cause}。上次修复未恢复正常，请将排查报告交给 IT，处理完成后验证恢复。`,
      action: 'verify_recovery',
      actionLabel: 'IT 已处理，验证恢复',
      automatic: '已停止自动重试',
    } as const;
  if (channel.recoveryStatus === 'self_healing')
    return {
      title: '正在自动自愈',
      description: `${issue.cause}。本轮已失败 ${channel.recoveryFailureCount || 0} 次，系统按退避计划重试，暂不需要人工操作。`,
      action: null,
      actionLabel: '',
      automatic:
        channel.collectPolicy === 'on_follow' && !channel.subscriptionCount
          ? '等待有效订阅后继续自愈'
          : '有限重试中',
    } as const;
  if (channel.recoveryStatus === 'observing')
    return {
      title: '已恢复，观察中',
      description:
        '已恢复有效采集，渠道按正常运行展示；下一次有效采集通过后结束观察，再次失败会重新标记异常并保留本轮故障计数。',
      action: channel.collectPolicy === 'manual' ? 'recover_check' : null,
      actionLabel: '采集确认',
      automatic:
        channel.collectPolicy === 'manual'
          ? '等待采集确认'
          : channel.collectPolicy === 'on_follow' && !channel.subscriptionCount
            ? '等待有效订阅后采集确认'
            : '等待下一次计划采集',
    } as const;
  const failed =
    channel.manualRequired ||
    ['failed', 'partial_failed', 'timeout'].includes(
      channel.lastRunStatus || '',
    ) ||
    validation?.validationStatus === 'failed';
  if (failed) {
    const scheduled =
      channel.collectPolicy === 'always' ||
      (channel.collectPolicy === 'on_follow' &&
        Number(channel.subscriptionCount) > 0);
    return {
      title: channel.manualRequired ? '自动重试已转人工处理' : issue.cause,
      description: channel.manualRequired
        ? `${issue.cause}。${issue.next}`
        : issue.next,
      action: channel.manualRequired ? 'recover' : 'validate',
      actionLabel: channel.manualRequired ? '一键修复' : '重新检测',
      automatic: channel.manualRequired
        ? '自动重试已停止'
        : scheduled
          ? '仍按退避策略自动探测'
          : '当前策略不会自动重试',
    } as const;
  }
  return {
    title:
      validation?.validationStatus === 'passed'
        ? '来源检测通过'
        : '未发现待处理故障',
    description: '',
    action: 'validate',
    actionLabel: '重新检测',
    automatic:
      channel.collectPolicy === 'manual'
        ? '仅手动采集'
        : channel.collectPolicy === 'on_follow' && !channel.subscriptionCount
          ? '等待有效订阅'
          : '按计划更新',
  } as const;
}

/** 只使用管理 API 已脱敏的业务字段，不导出配置、凭据和原始响应。 */
export function channelRecoveryReport(channel: AdminChannel, run?: AdminRun) {
  const diagnosis = diagnoseChannel(channel, run);
  return [
    '渠道故障诊断报告',
    `故障编号：${channel.recoveryIncidentId || '无'}`,
    `渠道：${channel.channelName} (${channel.channelId})`,
    `平台：${channel.platformName || '-'} / ${channel.platformKey || '-'}`,
    `归属：${channel.sourceScope} / Workspace ${channel.workspaceId || '-'}`,
    `采集方式：${channel.collectMode} / ${channel.adapterCode}`,
    `配置版本：${channel.configSchemaVersion || '-'} / ${channel.version ?? '-'}`,
    `恢复状态：${recoveryState(channel.recoveryStatus).label}`,
    `故障开始：${channel.recoveryStartedTime || '-'} UTC`,
    `本轮失败：${channel.recoveryFailureCount || 0}`,
    `最近成功：${channel.lastSuccessTime || '-'} UTC`,
    `最近失败：${channel.lastFailureTime || '-'} UTC`,
    `下次计划：${channel.manualRequired ? '等待人工处理' : channel.nextCollectTime || '-'}`,
    `影响：${channel.subscriptionCount || 0} 个有效订阅 / ${channel.subscriptionWorkspaceCount || 0} 个工作区`,
    `治理：${channel.lifecycleStatus} / ${channel.configStatus} / ${channel.complianceStatus}`,
    `判断：${diagnosis.title}`,
    `建议：${diagnosis.description}`,
    `错误码：${formatAdminText(channel.lastErrorCode, '-')}`,
    `错误摘要：${formatAdminText(channel.lastErrorMessage, '-')}`,
    `最近批次：${channel.lastCollectRecordId || '-'}`,
    `修复任务：${channel.recoveryRepairJobId || '-'} / ${channel.recoveryRepairJobStatus || '-'}`,
    `诊断证据：${run?.diagnosticSummary || '见渠道采集批次'}`,
  ].join('\n');
}
