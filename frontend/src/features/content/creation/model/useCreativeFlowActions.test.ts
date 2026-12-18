import { describe, expect, it, vi } from "vitest";
import { useCreativeFlowActions } from "./useCreativeFlowActions";
import type { CreativeFlowPorts } from "./useCreativeFlowActions";
import type { FlowContext, FlowStepResult } from "./creative-flow";
import type { CreativeBriefSnapshot } from "../api/creative-brief.api";
import type { CreativeBriefVersion } from "../api/creative-brief-version.api";
import type { CreativeGeneration } from "../api/creative-generation.api";
import type { ContentRevision, ContentRevisionWorkspace } from "../api/content-revision.api";

const sequence = ["ensureConditionsSaved", "enterPreparedWork", "ensureSourcesReviewed", "ensureMethodReviewed",
  "ensureSavedForFlow", "ensureFrozenInput", "prepareGeneration"] as const;

function fixture() {
  const facts: FlowContext = {
    blockedReason: null, recoveryPending: false, recoveryStage: "input", runningStage: null, conflict: false,
    deliveryEntered: false, currentPlan: false, currentCandidate: false, generationIntent: true,
    inputComplete: true, sourceRequired: false, sourceResolved: true, sourceAdopted: true,
    replicaMethodReady: true, currentQuote: false, working: true, frozen: false, actionLocked: false,
  };
  const calls: string[] = [];
  const performCalls = vi.fn();
  // 此资产只证动作层的typed端口装配；真实返回字段由Runtime及Owner资产另证。
  const brief = { briefId: "31", version: "1" } as CreativeBriefSnapshot;
  const head = { contentItemId: "21", version: "2", working: { bodyVersion: "3" } } as ContentRevisionWorkspace;
  const input = { versionId: "41" } as CreativeBriefVersion;
  const quote = { commandId: "51", job: null } as CreativeGeneration;
  const frozen = { contentBodyId: "61" } as ContentRevision;
  const step = <T>(name: string, value: T) => vi.fn(async (): Promise<FlowStepResult<T>> => {
    calls.push(name);
    return { kind: "done", value };
  });
  const ports = {
    context: () => facts,
    perform: async <T>(label: string, action: () => Promise<FlowStepResult<T>>) => {
      performCalls(label);
      return action();
    },
    ensureConditionsSaved: step("ensureConditionsSaved", brief),
    ensureSourcesReviewed: step("ensureSourcesReviewed", brief),
    ensureMethodReviewed: step("ensureMethodReviewed", brief),
    enterPreparedWork: step("enterPreparedWork", head),
    ensureSavedForFlow: step("ensureSavedForFlow", head),
    ensureFrozenInput: step("ensureFrozenInput", input),
    prepareGeneration: step("prepareGeneration", quote),
    startGeneration: step("startGeneration", { ...quote, job: { jobId: "71", status: "queued" } } as CreativeGeneration),
    currentWork: () => head,
    freezeWork: step("freezeWork", frozen),
  } satisfies CreativeFlowPorts;
  return { facts, calls, ports, head, input, performCalls, flow: useCreativeFlowActions(ports) };
}

describe("creative flow action assembly", () => {
  it("enters the editor after saving and source review without preparing a model or generation", async () => {
    const asset = fixture();
    expect(await asset.flow.prepareEditor()).toEqual({ kind: "done", value: asset.head });
    expect(asset.calls).toEqual(["ensureConditionsSaved", "ensureSourcesReviewed", "ensureMethodReviewed",
      "enterPreparedWork"]);
    expect(asset.ports.ensureFrozenInput).not.toHaveBeenCalled();
    expect(asset.ports.prepareGeneration).not.toHaveBeenCalled();
    expect(asset.ports.startGeneration).not.toHaveBeenCalled();
  });

  it.each(["ensureSourcesReviewed", "ensureMethodReviewed"] as const)(
    "keeps preparation on the same page when %s needs review", async (name) => {
      const asset = fixture();
      asset.ports[name].mockResolvedValueOnce({ kind: "waiting", reason: "review" });
      expect(await asset.flow.prepareEditor()).toEqual({ kind: "waiting", reason: "review" });
      expect(asset.ports.enterPreparedWork).not.toHaveBeenCalled();
      expect(asset.ports.prepareGeneration).not.toHaveBeenCalled();
      expect(asset.ports.startGeneration).not.toHaveBeenCalled();
    },
  );

  it("prepares a quote under a single lock and never starts generation automatically", async () => {
    const asset = fixture();
    expect(await asset.flow.beginGeneration()).toEqual({ kind: "waiting", reason: "confirmation" });
    expect(asset.calls).toEqual(sequence);
    expect(asset.performCalls).toHaveBeenCalledOnce();
    expect(asset.ports.prepareGeneration).toHaveBeenCalledWith(asset.head, asset.input, false);
    expect(asset.ports.startGeneration).not.toHaveBeenCalled();
    expect(asset.ports.freezeWork).not.toHaveBeenCalled();
  });

  it.each(sequence)("stops every later port when %s waits", async (name) => {
    const asset = fixture();
    asset.ports[name].mockResolvedValueOnce({ kind: "waiting", reason: "review" });
    expect(await asset.flow.beginGeneration()).toEqual({ kind: "waiting", reason: "review" });
    expect(asset.calls).toEqual(sequence.slice(0, sequence.indexOf(name)));
    for (const later of sequence.slice(sequence.indexOf(name) + 1)) expect(asset.ports[later]).not.toHaveBeenCalled();
    expect(asset.ports.startGeneration).not.toHaveBeenCalled();
  });

  it.each(sequence)("stops every later port when %s is blocked", async (name) => {
    const asset = fixture();
    asset.ports[name].mockResolvedValueOnce({ kind: "blocked", reason: "missing fact" });
    expect(await asset.flow.beginGeneration()).toEqual({ kind: "blocked", reason: "missing fact" });
    for (const later of sequence.slice(sequence.indexOf(name) + 1)) expect(asset.ports[later]).not.toHaveBeenCalled();
  });

  it("requires an explicit current quote before starting the original intent", async () => {
    const asset = fixture();
    expect((await asset.flow.confirmGeneration()).kind).toBe("blocked");
    expect(asset.ports.startGeneration).not.toHaveBeenCalled();
    asset.facts.currentQuote = true;
    expect(await asset.flow.confirmGeneration()).toEqual({ kind: "waiting", reason: "job" });
    expect(asset.ports.startGeneration).toHaveBeenCalledOnce();
    expect(asset.ports.prepareGeneration).not.toHaveBeenCalled();
  });

  it("freezes only the acknowledged saved head and stops on unknown saving", async () => {
    const asset = fixture();
    asset.ports.ensureSavedForFlow.mockResolvedValueOnce({ kind: "waiting", reason: "recovery" });
    expect(await asset.flow.saveFrozenWork()).toEqual({ kind: "waiting", reason: "recovery" });
    expect(asset.ports.freezeWork).not.toHaveBeenCalled();
    expect((await asset.flow.saveFrozenWork()).kind).toBe("done");
    expect(asset.ports.freezeWork).toHaveBeenCalledWith(asset.head);
  });

  it("does not create another generation intent when an existing work is opened", async () => {
    const asset = fixture();
    asset.facts.generationIntent = false;
    expect((await asset.flow.beginGeneration()).kind).toBe("blocked");
    expect(asset.performCalls).not.toHaveBeenCalled();
    expect(asset.calls).toEqual([]);
  });
});
