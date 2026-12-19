import { beforeEach, describe, expect, it, vi } from "vitest";
import { createPinia, setActivePinia } from "pinia";
import type { InspirationSubscriptionItem } from "../api";
import { listInspirationImageMedia, listInspirationSubscriptions, readAllInspirationChannels } from "../api/subscription.api";
import { useInspirationSubscriptionStore } from "./inspiration.subscription.store";

const diskPause = vi.hoisted(() => ({ nextGet: undefined as undefined | (() => Promise<void>), nextPut: undefined as undefined | (() => Promise<void>) }));

vi.mock("../api/subscription.api", () => ({
  listInspirationSubscriptions: vi.fn(), listInspirationImageMedia: vi.fn(),
  getInspirationSubscriptionDetail: vi.fn(), readAllInspirationChannels: vi.fn(), readInspirationChannel: vi.fn(),
}));
vi.mock("./subscription-item-window", async (importOriginal) => {
  const actual = await importOriginal<typeof import("./subscription-item-window")>();
  return { ...actual, SubscriptionItemWindow: class<T> extends actual.SubscriptionItemWindow<T> {
    constructor() {
      const pages = new Map<string, T[]>();
      super({ async get(key) { await diskPause.nextGet?.(); return JSON.parse(JSON.stringify(pages.get(key)!)) as T[]; },
        async put(key, items) { await diskPause.nextPut?.(); pages.set(key, JSON.parse(JSON.stringify(items)) as T[]); },
        async remove(key) { pages.delete(key); }, dispose() { pages.clear(); } });
    }
  } };
});

const list = vi.mocked(listInspirationSubscriptions);
function page(start: number) {
  return { hasMore: true, nextCursorItemId: start + 29, nextCursorFeedTime: `cursor-${start + 29}`,
    items: Array.from({ length: 30 }, (_, i) => ({ itemId: start + i } as InspirationSubscriptionItem)) };
}
beforeEach(() => { setActivePinia(createPinia()); vi.clearAllMocks(); diskPause.nextGet = undefined; diskPause.nextPut = undefined; });
describe("subscription store bounded history", () => {
  it("marks only the requested list while new items arrive and keeps stars independent", async () => {
    const store = useInspirationSubscriptionStore();
    const item = (itemId: number) => ({ channelId: 71, itemId, unread: true }) as InspirationSubscriptionItem;
    store.timeline = [{ ...item(501), starred: true }, item(502)];
    vi.mocked(readAllInspirationChannels).mockResolvedValue([]);
    const marking = store.markAllRead(undefined, ["501"]);
    store.timeline.unshift(item(503));
    await marking;
    expect(store.timeline.map(row => row.unread)).toEqual([true, false, true]);
    expect(store.timeline[1]?.starred).toBe(true);
    expect(readAllInspirationChannels).toHaveBeenCalledWith(undefined, ["501"]);
  });
  it("restores both directions from disk and resumes the farthest backend cursor", async () => {
    list.mockImplementation(async (query) => page(query?.cursorItemId ? Number(query.cursorItemId) + 1 : 1));
    const store = useInspirationSubscriptionStore();
    await store.loadTimeline();
    for (let n = 0; n < 19; n++) await store.loadMoreTimeline();
    expect(store.timeline.length).toBe(300);
    expect(store.timeline[0]?.itemId).toBe(301);
    expect(store.timelineNextCursorItemId).toBe(600);
    await store.restorePreviousWindow("timeline");
    expect(store.timeline[0]?.itemId).toBe(271);
    const calls = list.mock.calls.length;
    await store.loadMoreTimeline();
    expect(list.mock.calls.length).toBe(calls);
    expect(store.timeline.at(-1)?.itemId).toBe(600);
    await store.loadMoreTimeline();
    expect(list.mock.lastCall?.[0]?.cursorItemId).toBe(600);
    expect(store.timeline.at(-1)?.itemId).toBe(630);
  });
  it("first-page refresh keeps historical cursor and never grows past the cap", async () => {
    let start = 1000;
    list.mockImplementation(async () => page(start));
    const store = useInspirationSubscriptionStore();
    await store.loadTimeline();
    for (let n = 0; n < 15; n++) { start -= 30; await store.refreshTimeline({}, { silent: true }); }
    expect(store.timeline.length).toBe(300);
    expect(store.timelineNextCursorItemId).toBe(1029);
    const calls = list.mock.calls.length;
    for (let n = 0; n < 6; n++) await store.loadMoreTimeline();
    expect(list.mock.calls.length).toBe(calls);
    expect(store.timeline.at(-1)?.itemId).toBe(1029);
    await store.loadMoreTimeline();
    expect(list.mock.lastCall?.[0]?.cursorItemId).toBe(1029);
  });
  it("restores forward after reaching the end even when the server omits its final cursor", async () => {
    list.mockImplementation(async (query) => {
      const start = query?.cursorItemId ? Number(query.cursorItemId) + 1 : 1;
      return start >= 301 ? { ...page(start), hasMore: false, nextCursorItemId: undefined, nextCursorFeedTime: "" } : page(start);
    });
    const store = useInspirationSubscriptionStore();
    await store.loadTimeline();
    for (let n = 0; n < 10; n++) await store.loadMoreTimeline();
    expect(store.timelineHasMore).toBe(false);
    await store.restorePreviousWindow("timeline");
    expect(store.timelineHasMore).toBe(true);
    const calls = list.mock.calls.length;
    await store.loadMoreTimeline();
    expect(store.timeline.at(-1)?.itemId).toBe(330);
    expect(store.timelineHasMore).toBe(false);
    expect(list.mock.calls.length).toBe(calls);
  });
  it("late mark-all completion cannot change a newly activated workspace", async () => {
    let finish!: (value: never[]) => void;
    vi.mocked(readAllInspirationChannels).mockReturnValueOnce(new Promise((resolve) => { finish = resolve; }));
    const store = useInspirationSubscriptionStore();
    const pending = store.markAllRead();
    store.activateWorkspace("next");
    store.timeline = [{ itemId: 1, channelId: 1, unread: true } as InspirationSubscriptionItem];
    finish([]); await pending;
    expect(store.timeline[0]?.unread).toBe(true);
  });
  it("workspace reset fences late responses", async () => {
    let finish!: (value: ReturnType<typeof page>) => void;
    list.mockReturnValueOnce(new Promise((resolve) => { finish = resolve; }));
    const store = useInspirationSubscriptionStore();
    const pending = store.loadTimeline();
    await vi.waitFor(() => expect(list).toHaveBeenCalled());
    store.activateWorkspace("next");
    finish(page(1)); await pending;
    expect(store.timeline).toEqual([]);
    expect(store.workspaceKey).toBe("next");
  });

  it.each(["timeline", "imageTimeline"] as const)("keeps mark-all-read when %s history restoration is in flight", async (scope) => {
    const api = scope === "timeline" ? list : vi.mocked(listInspirationImageMedia);
    api.mockImplementation(async (query) => ({ ...page(query?.cursorItemId ? Number(query.cursorItemId) + 1 : 1),
      items: page(query?.cursorItemId ? Number(query.cursorItemId) + 1 : 1).items.map((item) => ({ ...item, channelId: 1, unread: true, media: { mediaKey: "image" } })),
    }) as never);
    vi.mocked(readAllInspirationChannels).mockResolvedValue([]);
    const store = useInspirationSubscriptionStore();
    await (scope === "timeline" ? store.loadTimeline() : store.loadImageTimeline());
    for (let i = 0; i < 10; i++) await (scope === "timeline" ? store.loadMoreTimeline() : store.loadMoreImageTimeline());
    let release!: () => void;
    const gate = new Promise<void>((resolve) => { release = resolve; });
    const entered = vi.fn();
    diskPause.nextGet = async () => { diskPause.nextGet = undefined; entered(); await gate; };
    const restoring = store.restorePreviousWindow(scope);
    await vi.waitFor(() => expect(entered).toHaveBeenCalled());
    const marking = store.markAllRead();
    await vi.waitFor(() => expect(readAllInspirationChannels).toHaveBeenCalled());
    release();
    await Promise.all([restoring, marking]);
    expect(store[scope]).toHaveLength(300);
    expect(store[scope].every((item) => item.unread === false)).toBe(true);
    await (scope === "timeline" ? store.loadMoreTimeline() : store.loadMoreImageTimeline());
    expect(store[scope].every((item) => item.unread === false)).toBe(true);
  });

  it("reads the latest live window when a restore queues behind mark-all-read", async () => {
    list.mockImplementation(async (query) => ({ ...page(query?.cursorItemId ? Number(query.cursorItemId) + 1 : 1),
      items: page(query?.cursorItemId ? Number(query.cursorItemId) + 1 : 1).items.map((item) => ({ ...item, channelId: 1, unread: true })),
    }));
    vi.mocked(readAllInspirationChannels).mockResolvedValue([]);
    const store = useInspirationSubscriptionStore();
    await store.loadTimeline();
    for (let i = 0; i < 10; i++) await store.loadMoreTimeline();
    let release!: () => void;
    const gate = new Promise<void>((resolve) => { release = resolve; });
    const entered = vi.fn();
    diskPause.nextPut = async () => { diskPause.nextPut = undefined; entered(); await gate; };
    const marking = store.markAllRead();
    await vi.waitFor(() => expect(entered).toHaveBeenCalled());
    const restoring = store.restorePreviousWindow("timeline");
    release();
    await Promise.all([marking, restoring]);
    expect(store.timeline.every((item) => item.unread === false)).toBe(true);
  });
});
