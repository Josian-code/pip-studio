const VERIFICATION_SHELL_PATTERN = /(?:环境异常|完成验证后即可继续访问|请.{0,12}完成(?:安全|访问)?验证|checking your browser|just a moment|performing security verification|protect against malicious bots|verifies? you are not a bot|verify you are human|enable javascript)/iu;

export function looksLikeVerificationShell(value) {
  const text = String(value || "").replace(/\s+/gu, " ").trim();
  return text.length > 0 && text.length <= 1600 && VERIFICATION_SHELL_PATTERN.test(text);
}

export function isNavigationRaceError(error) {
  const message = String(error?.message || error || "");
  return /execution context was destroyed|most likely because of a navigation|frame was detached|navigation interrupted/iu.test(
    message,
  );
}

export async function waitForNavigationStable(page, options = {}) {
  const waitMillis = positiveInt(options.waitMillis, 350);
  const loadStateTimeoutMillis = positiveInt(options.loadStateTimeoutMillis, 2_000);
  if (typeof page?.waitForLoadState === "function") {
    try {
      await page.waitForLoadState("domcontentloaded", { timeout: loadStateTimeoutMillis });
    } catch {
      // A redirect can replace the document while the load state is settling.
    }
  }
  if (typeof page?.waitForTimeout === "function") {
    await page.waitForTimeout(waitMillis);
  }
}

export async function withNavigationRetry(page, operation, options = {}) {
  const maxRetries = Math.max(0, positiveInt(options.maxRetries, 1));
  let retryCount = 0;
  while (true) {
    try {
      return await operation(retryCount);
    } catch (error) {
      if (!isNavigationRaceError(error) || retryCount >= maxRetries) {
        throw error;
      }
      retryCount += 1;
      await waitForNavigationStable(page, options);
    }
  }
}

export async function settleRenderedPage(page, options = {}) {
  const minimumWaitMillis = positiveInt(options.minimumWaitMillis, 1400);
  const maximumWaitMillis = Math.max(
    minimumWaitMillis,
    positiveInt(options.maximumWaitMillis, 3500),
  );
  const pollMillis = positiveInt(options.pollMillis, 250);
  const stableSamples = positiveInt(options.stableSamples, 2);
  const startedAt = Date.now();

  await page.waitForTimeout(minimumWaitMillis);
  let previous = await pageFingerprint(page);
  let stableCount = 0;
  while (Date.now() - startedAt + pollMillis <= maximumWaitMillis) {
    await page.waitForTimeout(pollMillis);
    const current = await pageFingerprint(page);
    if (current === previous) {
      stableCount += 1;
      if (stableCount >= stableSamples) return;
    } else {
      stableCount = 0;
      previous = current;
    }
  }
}

async function pageFingerprint(page) {
  return page.evaluate(() => {
    const text = String(document.body?.innerText || "").replace(/\s+/gu, " ").trim();
    return JSON.stringify({
      href: location.href,
      readyState: document.readyState,
      title: document.title,
      textLength: text.length,
      textHead: text.slice(0, 180),
      textTail: text.slice(-180),
    });
  });
}

function positiveInt(value, fallback) {
  const parsed = Number.parseInt(String(value ?? ""), 10);
  return Number.isFinite(parsed) && parsed > 0 ? parsed : fallback;
}
