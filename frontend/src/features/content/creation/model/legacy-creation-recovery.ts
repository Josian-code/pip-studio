import type { LocationQuery } from "vue-router";

const MAX_ID = 9223372036854775807n;

/** 原 Command 状态仅用于展示；未知值保持可辨识而不猜测执行结果。 */
const COMMAND_STATUS_LABELS: Record<string, string> = {
  approved: "已受理，执行结果待核对",
  awaitingConfirmation: "等待原确认",
  pendingConfirmation: "等待原确认",
  succeeded: "已完成，需核对原作品",
  failed: "失败，需核对原费用与结果",
  canceled: "已取消，需核对原费用与结果",
};
/** 原图文 Job 状态仅用于展示，不替代业务产物审阅。 */
const JOB_STATUS_LABELS: Record<string, string> = {
  queued: "排队中",
  running: "执行中",
  completed: "已完成，需核对原作品",
  failed: "失败，需核对原费用与结果",
  canceled: "已取消，需核对原费用与结果",
};
/** 旧创作指令允许的类别标签。 */
const COMMAND_TYPE_LABELS: Record<string, string> = {
  "content.generate_article": "图文创作",
  "content.generate_sticker_post": "贴图规划",
  "content.generate_media": "贴图生图",
};

export function legacyCommandTypeLabel(value: string | null) {
  return value ? COMMAND_TYPE_LABELS[value] ?? `原类型 ${value}` : "仅有原任务";
}

export function legacyCommandStatusLabel(value: string | null) {
  return value ? COMMAND_STATUS_LABELS[value] ?? `状态待核对（${value}）` : "状态待核对";
}

export function legacyJobStatusLabel(value: string) {
  return JOB_STATUS_LABELS[value] ?? `状态待核对（${value}）`;
}

/** 历史数据库 ID 必须无损传输，不能经 JS Number 转换。 */
export function legacyRecoveryId(value: unknown): string {
  if (typeof value !== "string" || !/^[1-9]\d{0,18}$/.test(value)) return "";
  return BigInt(value) <= MAX_ID ? value : "";
}

/** 保留原 URL 的来源和文字输入；只追加入口类型，不改写原 Command/Job 键。 */
export function legacyRecoveryLocation(query: LocationQuery, origin: "article" | "image") {
  if (!legacyRecoveryId(query["commandId"]) && !legacyRecoveryId(query["taskId"])) return null;
  return { path: "/creation/legacy-recovery", query: { ...query, legacyOrigin: origin } };
}

/** 从核对页返回完全相同的旧页面输入；路由只接受这两个固定创作入口。 */
export function legacyCreationReturnLocation(query: LocationQuery) {
  const origin = query["legacyOrigin"];
  if (origin !== "article" && origin !== "image") return null;
  const { legacyOrigin: _origin, ...original } = query;
  return { path: origin === "article" ? "/articles/new" : "/stickers/new", query: original };
}
