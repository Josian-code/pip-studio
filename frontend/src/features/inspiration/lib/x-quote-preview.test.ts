import { afterEach, expect, it, vi } from "vitest";
import { fetchQuotePreview } from "./x-quote-preview";

afterEach(() => { vi.unstubAllGlobals(); vi.useRealTimers(); });

it("shares a pending request and reuses its result until expiry", async () => {
  vi.useFakeTimers();
  const fetch = vi.fn(async () => Response.json({ tweet: { id: "101" } }));
  vi.stubGlobal("fetch", fetch);
  const first = fetchQuotePreview("author", "101");
  expect(fetchQuotePreview("author", "101")).toBe(first);
  await first;
  await fetchQuotePreview("author", "101");
  expect(fetch).toHaveBeenCalledTimes(1);
  vi.advanceTimersByTime(300001);
  await fetchQuotePreview("author", "101");
  expect(fetch).toHaveBeenCalledTimes(2);
});

it("retries unsuccessful previews on the next visit", async () => {
  const fetch = vi.fn().mockResolvedValueOnce(new Response(null, { status: 503 }))
    .mockResolvedValueOnce(Response.json({ tweet: { id: "102" } }));
  vi.stubGlobal("fetch", fetch);
  expect(await fetchQuotePreview("author", "102")).toBeUndefined();
  expect(await fetchQuotePreview("author", "102")).toEqual({ id: "102" });
});
