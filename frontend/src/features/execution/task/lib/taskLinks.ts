import type { RouteLocationRaw } from "vue-router";
import type { TaskBucket, TaskCategory, TaskTarget, WorkspaceTask } from "../api/task-feed.api";

/** 任务中心按用户能理解的业务类别筛选。 */
export const TASK_CATEGORIES: { value: TaskCategory | ""; label: string }[] = [
  { value: "", label: "全部类型" },
  { value: "article", label: "图文创作" },
  { value: "image", label: "图片创作" },
  { value: "publish", label: "发布" },
  { value: "source", label: "资料读取" },
  { value: "inspiration", label: "灵感" },
  { value: "account", label: "账号" },
  { value: "assistant", label: "助手" },
  { value: "operation", label: "运营导入" },
];

/** 分组是业务处理顺序，不能从执行状态推测。 */
export const TASK_BUCKETS: { value: TaskBucket | ""; label: string }[] = [
  { value: "", label: "全部" },
  { value: "attention", label: "待处理" },
  { value: "active", label: "进行中" },
  { value: "ended", label: "已结束" },
];

/** 仅使用创作页已支持的定位键，不执行服务端下发的 URL。 */
const CREATION_KEYS: Record<string, string> = {
  "content.article.generate": "commandId",
  "content.image.generate": "commandId",
  "content.replica.analysis": "analysisCommandId",
  "content.article.edit": "editCommandId",
  "content.image.edit": "imageEditCommandId",
  "content.workbench.review": "reviewCommandId",
};

/** 只进入当前任务的真实业务对象。缺失定位信息时由原详情展示执行记录。 */
export function taskDestination(item: WorkspaceTask, target?: TaskTarget): RouteLocationRaw | null {
  const { workspaceId, locator, actions } = item;
  if (actions.includes("plan") && locator.planId) {
    const targetId = target?.targetId ?? locator.targetId;
    if (!targetId || !item.targets.some((row) => row.targetId === targetId)) return null;
    return { path: "/publish/plan", query: { workspaceId, planId: locator.planId, targetId } };
  }
  if (item.category === "operation") return { path: "/operation/analytics" };
  if (!actions.includes("creation")) return null;
  if (item.type === "content.source.resolve")
    return { path: "/creation", query: { workspaceId, sourceJobId: item.jobId } };
  const key = CREATION_KEYS[item.type];
  if (!key || !locator.commandId) return null;
  const query: Record<string, string> = { workspaceId, [key]: locator.commandId };
  if (locator.itemId) query["itemId"] = locator.itemId;
  if (item.resultStatus === "billing") query["taskView"] = "usage";
  if (key === "commandId" && locator.candidateBodyId) query["candidateBodyId"] = locator.candidateBodyId;
  return { path: "/creation", query };
}

/** 发布计划实际操作始终回原页面再次确认。 */
export function targetAction(target: TaskTarget) {
  if (target.resultStatus === "unknown") return "去核对";
  if (target.resultStatus === "needsAttention") return "查看异常";
  if (target.resultStatus === "handoffReady") return "继续交接";
  if (target.canPrepareAgain) return "重新准备";
  if (target.resultStatus === "failed") return "查看原因";
  return ["pending", "running"].includes(target.resultStatus) ? "查看计划" : "看回执";
}

export function taskAction(item: WorkspaceTask): string {
  const target = item.targets.find((row) => row.targetId === item.locator.targetId);
  if (target && item.targets.length > 1) return "查看各目标";
  if (target) return targetAction(target);
  if (item.category === "operation") return item.status === "failed" ? "重新预览报表" : "查看复盘";
  if (item.resultStatus === "failed") return "查看原因";
  if (item.resultStatus === "billing") return "查看用量";
  if (item.resultStatus === "partial") return "查看可用图片";
  if (item.locator.candidateBodyId) return "看候选稿";
  if (item.actions.includes("creation")) return "回到创作";
  return "查看详情";
}

export function taskDetailRoute(jobId: string): RouteLocationRaw {
  return { path: "/tasks/detail", query: { jobId } };
}

/** 服务端数据库本地时间按原值展示，不做计时器式进度推断。 */
export function taskDate(value: string, showDay = true) {
  return value.replace("T", " ").slice(showDay ? 5 : 11, 16);
}
