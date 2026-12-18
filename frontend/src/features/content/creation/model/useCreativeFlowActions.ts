import type { CreativeBriefSnapshot } from "../api/creative-brief.api";
import type { CreativeBriefVersion } from "../api/creative-brief-version.api";
import type { CreativeGeneration } from "../api/creative-generation.api";
import type { ContentRevision, ContentRevisionWorkspace } from "../api/content-revision.api";
import type { FlowContext, FlowStepResult } from "./creative-flow";

/** 动作层只调用Runtime提供的真实步骤；不复制API、正文、定位或业务状态。 */
export interface CreativeFlowPorts {
  context: () => FlowContext;
  perform: <T>(label: string, action: () => Promise<FlowStepResult<T>>) => Promise<FlowStepResult<T>>;
  ensureConditionsSaved: () => Promise<FlowStepResult<CreativeBriefSnapshot>>;
  ensureSourcesReviewed: (brief: CreativeBriefSnapshot) => Promise<FlowStepResult<CreativeBriefSnapshot>>;
  ensureMethodReviewed: (brief: CreativeBriefSnapshot) => Promise<FlowStepResult<CreativeBriefSnapshot>>;
  enterPreparedWork: (brief: CreativeBriefSnapshot) => Promise<FlowStepResult<ContentRevisionWorkspace>>;
  ensureSavedForFlow: (head: ContentRevisionWorkspace) => Promise<FlowStepResult<ContentRevisionWorkspace>>;
  ensureFrozenInput: (brief: CreativeBriefSnapshot) => Promise<FlowStepResult<CreativeBriefVersion>>;
  prepareGeneration: (head: ContentRevisionWorkspace, input: CreativeBriefVersion, direct: boolean) => Promise<FlowStepResult<CreativeGeneration>>;
  startGeneration: () => Promise<FlowStepResult<CreativeGeneration>>;
  currentWork: () => ContentRevisionWorkspace | null;
  freezeWork: (head: ContentRevisionWorkspace) => Promise<FlowStepResult<ContentRevision>>;
}

/** 单次点击只连续经过无需额外确认的步骤；四类停点不会由恢复/轮询自动越过。 */
export function useCreativeFlowActions(ports: CreativeFlowPorts) {
  function blocked(): FlowStepResult<never> | null {
    const facts = ports.context();
    if (facts.blockedReason) return { kind: "blocked", reason: facts.blockedReason };
    if (facts.recoveryPending) return { kind: "waiting", reason: "recovery" };
    if (facts.runningStage) return { kind: "waiting", reason: "job" };
    if (facts.conflict) return { kind: "blocked", reason: "请先处理工作稿版本冲突" };
    if (facts.actionLocked) return { kind: "blocked", reason: "正在处理当前操作" };
    return null;
  }

  /** 保存本次条件和必要来源确认后进入编辑器，不依赖 AI 模型或生成报价。 */
  async function prepareEditor(): Promise<FlowStepResult<ContentRevisionWorkspace>> {
    const stop = blocked();
    if (stop) return stop;
    return ports.perform("进入编辑器", async () => {
      const conditions = await ports.ensureConditionsSaved();
      if (conditions.kind !== "done") return conditions;
      const sources = await ports.ensureSourcesReviewed(conditions.value);
      if (sources.kind !== "done") return sources;
      const method = await ports.ensureMethodReviewed(sources.value);
      if (method.kind !== "done") return method;
      return ports.enterPreparedWork(method.value);
    });
  }

  /** 保存条件/来源/工作稿并准备原报价，到费用确认即停止，不调用start。 */
  async function beginGeneration(direct = false): Promise<FlowStepResult<CreativeGeneration>> {
    const stop = blocked();
    if (stop) return stop;
    if (!ports.context().generationIntent) return { kind: "blocked", reason: "请明确选择生成另一版" };
    return ports.perform("开始创作", async () => {
      const conditions = await ports.ensureConditionsSaved();
      if (conditions.kind !== "done") return conditions;
      const work = await ports.enterPreparedWork(conditions.value);
      if (work.kind !== "done") return work;
      const sources = await ports.ensureSourcesReviewed(conditions.value);
      if (sources.kind !== "done") return sources;
      const method = await ports.ensureMethodReviewed(sources.value);
      if (method.kind !== "done") return method;
      const saved = await ports.ensureSavedForFlow(work.value);
      if (saved.kind !== "done") return saved;
      const input = await ports.ensureFrozenInput(method.value);
      if (input.kind !== "done") return input;
      const quote = await ports.prepareGeneration(saved.value, input.value, direct);
      if (quote.kind !== "done") return quote;
      return { kind: "waiting", reason: "confirmation" };
    });
  }

  /** 只由用户对当前原报价的明确确认触发，不准备新报价替代原报价。 */
  async function confirmGeneration(): Promise<FlowStepResult<CreativeGeneration>> {
    const stop = blocked();
    if (stop) return stop;
    if (!ports.context().currentQuote) return { kind: "blocked", reason: "当前报价已失效，请重新准备" };
    return ports.perform("确认并生成", async () => {
      const started = await ports.startGeneration();
      if (started.kind !== "done") return started;
      return started.value.job?.status === "queued" || started.value.job?.status === "running"
        ? { kind: "waiting", reason: "job" } : started;
    });
  }

  /** 精确保存凭证传给冻结步骤；不得从后来的工作区头重新组装本次冻结。 */
  async function saveFrozenWork(): Promise<FlowStepResult<ContentRevision>> {
    const stop = blocked();
    if (stop) return stop;
    const head = ports.currentWork();
    if (!head?.working) return { kind: "blocked", reason: "尚无可定稿工作稿" };
    return ports.perform("保存定稿", async () => {
      const saved = await ports.ensureSavedForFlow(head);
      if (saved.kind !== "done") return saved;
      return ports.freezeWork(saved.value);
    });
  }

  return { prepareEditor, beginGeneration, confirmGeneration, saveFrozenWork };
}
