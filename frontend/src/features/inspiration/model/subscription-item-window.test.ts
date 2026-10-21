import { afterEach, describe, expect, it, vi } from "vitest";
import { SubscriptionItemWindow } from "./subscription-item-window";
import type { PageStorage } from "./subscription-item-window";
function storage() {
  const pages = new Map<string, number[]>();
  return {
    pages,
    async get(key: string) { return pages.get(key)!.slice(); },
    async put(key: string, items: number[]) { pages.set(key, items.slice()); },
    async remove(key: string) { pages.delete(key); },
    dispose() { pages.clear(); },
  } satisfies PageStorage<number> & { pages: Map<string, number[]> };
}
describe("subscription data window", () => {
  afterEach(() => vi.unstubAllGlobals());
  it("creates storage lazily without requiring the HTTPS-only randomUUID API", async () => {
    const getRandomValues = vi.fn((values: Uint32Array) => values.fill(42));
    const open = vi.fn(() => { throw new Error("fixture_open"); });
    vi.stubGlobal("crypto", { getRandomValues });
    vi.stubGlobal("indexedDB", { open });
    const window = new SubscriptionItemWindow<number>();
    try {
      await window.append([1, 2]);
      expect(getRandomValues).not.toHaveBeenCalled();
      expect(open).not.toHaveBeenCalled();
      await expect(window.append(Array.from({ length: 330 }, (_, i) => i))).rejects.toThrow("fixture_open");
      expect(open).toHaveBeenCalledWith(expect.stringMatching(/^pip-subscription-window-\d+-42-42-42-42$/), 1);
    } finally { window.dispose(); }
  });
  it("bounds long sessions and restores every page in both directions", async () => {
    const disk = storage();
    const window = new SubscriptionItemWindow<number>(disk);
    let items: number[] = [];
    for (let page = 0; page < 100; page++) {
      items = await window.append([...items, ...Array.from({ length: 30 }, (_, i) => page * 30 + i)]);
      expect(items.length).toBeLessThanOrEqual(300);
    }
    expect(items).toEqual(Array.from({ length: 300 }, (_, i) => 2700 + i));
    while (window.hasPrevious) {
      items = await window.previous(items);
      expect(items.length).toBe(300);
      expect(items.every((item, index) => item === items[0]! + index)).toBe(true);
    }
    expect(items[0]).toBe(0);
    while (window.hasNext) items = await window.next(items);
    expect(items.at(-1)).toBe(2999);
    window.dispose(); expect(disk.pages.size).toBe(0);
  });
  it("bounds repeated refreshes while preserving evicted tail order", async () => {
    const window = new SubscriptionItemWindow<number>(storage());
    let items = Array.from({ length: 300 }, (_, i) => i);
    for (let n = 1; n <= 70; n++) items = await window.prepend([-n, ...items]);
    expect(items.length).toBe(300); expect(items[0]).toBe(-70);
    while (window.hasNext) items = await window.next(items);
    expect(items).toEqual(Array.from({ length: 300 }, (_, i) => i));
  });
  it("updates archived state without expanding the in-memory window", async () => {
    const window = new SubscriptionItemWindow<number>(storage());
    let items = await window.append(Array.from({ length: 330 }, (_, i) => i));
    await window.updateArchived((item) => -item);
    items = await window.previous(items);
    expect(items.slice(0, 30)).toEqual(Array.from({ length: 30 }, (_, i) => -i));
    expect(items.length).toBe(300);
  });
  it("storage failure does not discard a page or advance counters", async () => {
    const disk = storage(); disk.put = async () => { throw new Error("quota"); };
    const window = new SubscriptionItemWindow<number>(disk);
    const items = Array.from({ length: 330 }, (_, i) => i);
    await expect(window.append(items)).rejects.toThrow("quota");
    expect(window.hasPrevious).toBe(false); expect(items.length).toBe(330);
  });
});
