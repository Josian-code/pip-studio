import assert from "node:assert/strict";
import test from "node:test";

import {
  isNavigationRaceError,
  looksLikeVerificationShell,
  settleRenderedPage,
  withNavigationRetry,
} from "./page-policy.mjs";

test("verification and browser challenge shells are rejected", () => {
  assert.equal(looksLikeVerificationShell("环境异常，完成验证后即可继续访问"), true);
  assert.equal(looksLikeVerificationShell("Just a moment... Checking your browser"), true);
  assert.equal(looksLikeVerificationShell(
    "Performing security verification. This website uses a security service to protect against malicious bots.",
  ), true);
  assert.equal(looksLikeVerificationShell("本文分析访问验证系统的实现原理，并给出完整工程方案。"), false);
});

test("render settling waits through a changing challenge page until the DOM is stable", async () => {
  const fingerprints = ["challenge", "article", "article"];
  const waits = [];
  const page = {
    waitForTimeout: async (millis) => waits.push(millis),
    evaluate: async () => fingerprints.shift() || "article",
  };

  await settleRenderedPage(page, {
    minimumWaitMillis: 1200,
    maximumWaitMillis: 2200,
    pollMillis: 200,
    stableSamples: 1,
  });

  assert.deepEqual(waits, [1200, 200, 200]);
});

test("navigation races are retried once after the document settles", async () => {
  let attempts = 0;
  const waits = [];
  const page = {
    waitForLoadState: async () => {},
    waitForTimeout: async (millis) => waits.push(millis),
  };

  const result = await withNavigationRetry(page, async () => {
    attempts += 1;
    if (attempts === 1) {
      throw new Error("page.evaluate: Execution context was destroyed, most likely because of a navigation");
    }
    return "article";
  }, { maxRetries: 1, waitMillis: 120 });

  assert.equal(result, "article");
  assert.equal(attempts, 2);
  assert.deepEqual(waits, [120]);
  assert.equal(isNavigationRaceError(new Error("frame was detached")), true);
  assert.equal(isNavigationRaceError(new Error("content_not_found")), false);
});
