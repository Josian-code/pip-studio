import { describe, expect, it } from "vitest";
import type { TaskTarget, WorkspaceTask } from "../api/task-feed.api";
import { targetAction, taskAction, taskDestination } from "./taskLinks";

const item: WorkspaceTask = {
  groupKey: "command:44",
  version: "1",
  jobId: "9007199254740993",
  workspaceId: "42",
  category: "article",
  title: "作品",
  displayType: "图文创作",
  type: "content.article.generate",
  bucket: "ended",
  accountName: null,
  status: "completed",
  resultStatus: "completed",
  stageLabel: "已生成候选稿",
  createdAt: "",
  changedAt: "",
  inFlight: false,
  progress: null,
  targets: [],
  actions: ["creation"],
  locator: {
    itemId: "88",
    commandId: "44",
    candidateBodyId: "9007199254740995",
    planId: null,
    targetId: null,
    retryOfCommandId: null,
  },
};
const target: TaskTarget = {
  jobId: "12",
  targetId: "5",
  accountId: "8",
  platformName: "微信",
  accountName: "城市周刊",
  action: "saveDraft",
  actionLabel: "保存草稿",
  resultStatus: "unknown",
  stageLabel: "结果待核对",
  changedAt: "",
  canPrepareAgain: false,
};

describe("任务下一步", () => {
  it("保留原始工作空间、版本与大整数编号，缺少定位信息时不猜测", () => {
    expect(taskAction(item)).toBe("看候选稿");
    expect(taskDestination(item)).toEqual({
      path: "/creation",
      query: {
        workspaceId: "42",
        itemId: "88",
        commandId: "44",
        candidateBodyId: "9007199254740995",
      },
    });
    expect(taskDestination({ ...item, locator: { ...item.locator, commandId: null } })).toBeNull();
    expect(taskDestination({ ...item, type: "https://invalid.example" })).toBeNull();
    expect(taskDestination({ ...item, actions: [] })).toBeNull();
  });
  it("分析、改稿、审阅与来源读取使用各自的恢复键", () => {
    for (const [type, field] of Object.entries({
      "content.replica.analysis": "analysisCommandId",
      "content.article.edit": "editCommandId",
      "content.image.edit": "imageEditCommandId",
      "content.workbench.review": "reviewCommandId",
    }))
      expect(taskDestination({ ...item, type })).toEqual({
        path: "/creation",
        query: { workspaceId: "42", itemId: "88", [field]: "44" },
      });
    expect(taskDestination({ ...item, type: "content.source.resolve" })).toEqual({
      path: "/creation",
      query: { workspaceId: "42", sourceJobId: "9007199254740993" },
    });
  });
  it("发布必须带计划内精确目标，核对和重备都不直接提交", () => {
    const plan: WorkspaceTask = {
      ...item,
      category: "publish",
      type: "publish.plan.target.deliver",
      targets: [target],
      locator: { ...item.locator, planId: "17", targetId: "5" },
      actions: ["plan"],
    };
    expect(taskAction(plan)).toBe("去核对");
    expect(taskDestination(plan)).toEqual({
      path: "/publish/plan",
      query: { workspaceId: "42", planId: "17", targetId: "5" },
    });
    expect(taskDestination(plan, { ...target, targetId: "6" })).toBeNull();
    expect(taskDestination({ ...plan, targets: [] })).toBeNull();
    expect(targetAction({ ...target, resultStatus: "needsAttention" })).toBe("查看异常");
    expect(targetAction({ ...target, resultStatus: "failed" })).toBe("查看原因");
    expect(targetAction({ ...target, resultStatus: "failed", canPrepareAgain: true })).toBe("重新准备");
  });
});
