/** 前台步骤结果；HTTP成功不代表已审阅、已收费确认或已采用。 */
export type FlowStepResult<T> =
  | { kind: "done"; value: T }
  | { kind: "waiting"; reason: "job" | "review" | "confirmation" | "recovery" }
  | { kind: "blocked"; reason: string; notified?: boolean };

/** 仅为页面阶段，不创建第二套业务状态或数据库字段。 */
export type CreativeFlowStage = "input" | "work" | "delivery";
export type CreativeFlowState = "blocked" | "recovering" | "running" | "conflict" | "delivery" | "candidate"
  | "input" | "source" | "sourceReview" | "method" | "ready" | "quote" | "editing" | "frozen";
export type CreativeFlowAction = "repair" | "recover" | "observe" | "compare" | "reviewDelivery" | "adoptCandidate"
  | "nextInput" | "readSources" | "adoptSources" | "reviewMethod" | "prepareGeneration" | "startGeneration"
  | "freezeWork" | "enterDelivery";

/** 从现有store、任务定位和Persistence投影，不包含API、Ref或可变正文。 */
export interface FlowContext {
  blockedReason: string | null;
  recoveryPending: boolean;
  recoveryStage: CreativeFlowStage;
  runningStage: CreativeFlowStage | null;
  conflict: boolean;
  deliveryEntered: boolean;
  currentPlan: boolean;
  currentCandidate: boolean;
  generationIntent: boolean;
  inputComplete: boolean;
  sourceRequired: boolean;
  sourceResolved: boolean;
  sourceAdopted: boolean;
  replicaMethodReady: boolean;
  currentQuote: boolean;
  working: boolean;
  frozen: boolean;
  actionLocked: boolean;
}

export interface CreativeFlowView {
  stage: CreativeFlowStage;
  state: CreativeFlowState;
  mainAction: CreativeFlowAction;
  label: string;
  disabledReason: string | null;
}

/** 按执行方案11.2.1的固定优先级计算当前动作，不写事实或启动请求。 */
export function deriveCreativeFlow(context: FlowContext): CreativeFlowView {
  const view = (stage: CreativeFlowStage, state: CreativeFlowState, mainAction: CreativeFlowAction,
    label: string, disabledReason: string | null = null): CreativeFlowView => ({
    stage, state, mainAction, label,
    disabledReason: disabledReason ?? (context.actionLocked ? "正在处理当前操作" : null),
  });
  if (context.blockedReason) return view(context.recoveryStage, "blocked", "repair", "修复创作条件", context.blockedReason);
  if (context.recoveryPending) return view(context.recoveryStage, "recovering", "recover", "核对原操作");
  if (context.runningStage) return view(context.runningStage, "running", "observe", "查看任务进度");
  if (context.conflict) return view("work", "conflict", "compare", "对比版本");
  if (context.deliveryEntered && context.currentPlan) return view("delivery", "delivery", "reviewDelivery", "审阅发送目标");
  if (context.currentCandidate) return view("work", "candidate", "adoptCandidate", "使用这个结果");
  if (context.generationIntent) {
    if (!context.inputComplete) return view("input", "input", "nextInput", "下一步");
    if (context.sourceRequired && !context.sourceResolved) return view("input", "source", "readSources", "读取资料");
    if (context.sourceRequired && !context.sourceAdopted) return view("input", "sourceReview", "adoptSources", "使用这些资料");
    if (!context.replicaMethodReady) return view("input", "method", "reviewMethod", "分析创作思路");
    if (!context.currentQuote) return view("input", "ready", "prepareGeneration", "开始创作");
    return view("input", "quote", "startGeneration", "确认并生成");
  }
  if (context.working) return view("work", "editing", "freezeWork", "保存定稿");
  if (context.frozen) return view("work", "frozen", "enterDelivery", "准备发送");
  return view("input", "input", "nextInput", "下一步");
}
