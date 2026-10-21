/** 后台账号与平台选项只读取当前数据库页，禁止请求所有账号。 */
export const ADMIN_ACCOUNT_PAGE_SIZE = 20;

/** 名称和外部账号标识的检索长度，与后台查询契约一致。 */
export const ADMIN_ACCOUNT_QUERY_MAX_LENGTH = 100;

/** 账号连接事实与发布资格分开表达，与后端授权状态枚举一致。 */
export const ADMIN_ACCOUNT_AUTH_STATUS_OPTIONS = [
  { label: '未配置', value: 'unconfigured' },
  { label: '缺少凭据', value: 'missing_secret' },
  { label: '已配置待验证', value: 'configured' },
  { label: '凭据已验证，接口权限待核实', value: 'credential_verified' },
  { label: '授权已验证', value: 'authorized' },
  { label: '授权已过期', value: 'expired' },
  { label: '授权已撤销', value: 'revoked' },
];

/** 稳定身份的证据来源，与用户手填档案分开显示。 */
export const ADMIN_ACCOUNT_IDENTITY_LABELS: Record<string, string> = {
  unknown: '尚未核实',
  userReported: '用户填写',
  providerVerified: '平台核实',
};

/** 根据已有证据显示存储连接状态，不派生永久可发送标记。 */
export function adminAccountAuthLabel(value: string) {
  return ADMIN_ACCOUNT_AUTH_STATUS_OPTIONS.find((option) => option.value === value)
    ?.label || value || '未配置';
}

/** 连接状态的视觉提示不替代后台安全判断。 */
export function adminAccountAuthColor(value: string) {
  if (value === 'authorized' || value === 'credential_verified') return 'green';
  if (value === 'expired' || value === 'revoked') return 'red';
  if (value === 'configured' || value === 'missing_secret') return 'orange';
  return 'default';
}

/** 账号启停与连接状态分别展示，未知业务状态保留原值。 */
export function adminAccountStatusLabel(value: string) {
  return ({ active: '已启用', disabled: '已停用', deleted: '已删除' } as Record<string, string>)[value] || value || '未记录';
}
