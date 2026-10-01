import { describe, expect, it } from "vitest";
import { deriveCreativeFlow } from "./creative-flow";
import type { FlowContext, CreativeFlowState, CreativeFlowStage } from "./creative-flow";

function context(changes: Partial<FlowContext> = {}): FlowContext {
  return {
    blockedReason: null, recoveryPending: false, recoveryStage: "input", runningStage: null, conflict: false,
    deliveryEntered: false, currentPlan: false, currentCandidate: false, generationIntent: true,
    inputComplete: true, sourceRequired: false, sourceResolved: false, sourceAdopted: false,
    replicaMethodReady: true, currentQuote: false, working: false, frozen: false, actionLocked: false,
    ...changes,
  };
}

describe("creative flow projection", () => {
  const cases: [Partial<FlowContext>, CreativeFlowState, CreativeFlowStage][] = [
    [{ blockedReason: "no permission", recoveryPending: true, runningStage: "work" }, "blocked", "input"],
    [{ recoveryPending: true, recoveryStage: "work", runningStage: "work", conflict: true }, "recovering", "work"],
    [{ runningStage: "work", conflict: true, currentCandidate: true }, "running", "work"],
    [{ conflict: true, deliveryEntered: true, currentPlan: true, currentCandidate: true }, "conflict", "work"],
    [{ deliveryEntered: true, currentPlan: true, currentCandidate: true }, "delivery", "delivery"],
    [{ currentCandidate: true, inputComplete: false }, "candidate", "work"],
    [{ inputComplete: false, sourceRequired: true }, "input", "input"],
    [{ sourceRequired: true, sourceResolved: false, replicaMethodReady: false }, "source", "input"],
    [{ sourceRequired: true, sourceResolved: true, sourceAdopted: false, replicaMethodReady: false }, "sourceReview", "input"],
    [{ sourceRequired: true, sourceResolved: true, sourceAdopted: true, replicaMethodReady: false }, "method", "input"],
    [{ currentQuote: false, working: true }, "ready", "input"],
    [{ currentQuote: true, working: true }, "quote", "input"],
    [{ generationIntent: false, working: true, frozen: true, currentQuote: true }, "editing", "work"],
    [{ generationIntent: false, frozen: true }, "frozen", "work"],
  ];
  it.each(cases)("derives the fixed priority for %j", (changes, state, stage) => {
    expect(deriveCreativeFlow(context(changes))).toMatchObject({ state, stage });
  });

  it("does not let a stale quote or missing quote start generation when opening an existing work", () => {
    for (const currentQuote of [true, false]) {
      expect(deriveCreativeFlow(context({ generationIntent: false, working: true, currentQuote })).mainAction)
        .toBe("freezeWork");
    }
  });

  it("keeps the original task or recovery stage and never introduces a fourth stage", () => {
    for (const runningStage of ["input", "work", "delivery"] as const) {
      expect(deriveCreativeFlow(context({ runningStage })).stage).toBe(runningStage);
      expect(deriveCreativeFlow(context({ recoveryPending: true, recoveryStage: runningStage })).stage).toBe(runningStage);
    }
  });

  it("leaves the context untouched and conveys busy separately from state", () => {
    const facts = Object.freeze(context({ working: true, generationIntent: false, actionLocked: true }));
    expect(deriveCreativeFlow(facts)).toMatchObject({ state: "editing", mainAction: "freezeWork", disabledReason: "正在处理当前操作" });
    expect(facts.generationIntent).toBe(false);
  });
});
