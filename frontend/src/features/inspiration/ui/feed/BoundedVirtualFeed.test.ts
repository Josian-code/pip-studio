import { createApp, h, nextTick, ref, type Component } from "vue";
import { afterEach, describe, expect, it, vi } from "vitest";

import BoundedVirtualFeed from "./BoundedVirtualFeed.vue";

describe("BoundedVirtualFeed", () => {
  afterEach(() => {
    vi.restoreAllMocks();
    document.body.innerHTML = "";
  });

  it.each(["workspace", "picker"])("keeps a large cursor result inside its %s scroll container", async (surface) => {
    vi.spyOn(HTMLElement.prototype, "getBoundingClientRect").mockImplementation(function (this: HTMLElement) {
      const height = this.classList.contains("inspiration-virtual-item") ? 120 : 800;
      return {
        bottom: height,
        height,
        left: 0,
        right: 1200,
        top: 0,
        width: 1200,
        x: 0,
        y: 0,
        toJSON: () => ({}),
      };
    });
    vi.spyOn(HTMLElement.prototype, "offsetHeight", "get").mockReturnValue(120);
    vi.spyOn(HTMLElement.prototype, "offsetWidth", "get").mockReturnValue(1200);
    Object.defineProperty(window, "innerHeight", { configurable: true, value: 800 });
    Object.defineProperty(window, "innerWidth", { configurable: true, value: 1200 });
    const scrollHost = document.createElement("div");
    if (surface === "workspace") scrollHost.className = "studio-content";
    else scrollHost.dataset["feedScroll"] = "";
    const host = document.createElement("div");
    scrollHost.appendChild(host);
    document.body.appendChild(scrollHost);
    const items = Array.from({ length: 1000 }, (_, index) => ({ id: index + 1 }));
    const app = createApp({
      render: () => h(BoundedVirtualFeed as unknown as Component, {
        className: "test-feed",
        estimateSize: 120,
        itemKey: (item: { id: number }) => item.id,
        items,
        overscan: 6,
      }, {
        default: ({ item }: { item: { id: number } }) => h("article", String(item.id)),
      }),
    });

    app.mount(host);
    await nextTick();
    await nextTick();

    await vi.waitFor(() => {
      const rendered = host.querySelectorAll(".inspiration-virtual-item");
      expect(rendered.length).toBeGreaterThan(0);
      expect(rendered.length).toBeLessThan(40);
    });
    expect(host.querySelector<HTMLElement>(".inspiration-virtual-feed")?.style.height).not.toBe("0px");
    scrollHost.scrollTop = 12000;
    scrollHost.dispatchEvent(new Event("scroll"));
    await nextTick();
    await nextTick();
    const renderedAfterScroll = Array.from(
      host.querySelectorAll<HTMLElement>(".inspiration-virtual-item")
    );
    expect(renderedAfterScroll.length).toBeGreaterThan(0);
    expect(Math.max(...renderedAfterScroll.map((item) => Number(item.dataset["index"] || 0)))).toBeGreaterThan(0);
    app.unmount();
  });

  it("preserves the scroll position when a growing feed switches to virtualization", async () => {
    vi.spyOn(HTMLElement.prototype, "getBoundingClientRect").mockImplementation(function (this: HTMLElement) {
      const height = this.classList.contains("inspiration-virtual-item") ? 120 : 800;
      return {
        bottom: height,
        height,
        left: 0,
        right: 1200,
        top: 0,
        width: 1200,
        x: 0,
        y: 0,
        toJSON: () => ({}),
      };
    });
    vi.spyOn(HTMLElement.prototype, "offsetHeight", "get").mockReturnValue(120);
    vi.spyOn(HTMLElement.prototype, "offsetWidth", "get").mockReturnValue(1200);
    Object.defineProperty(window, "innerHeight", { configurable: true, value: 800 });
    Object.defineProperty(window, "innerWidth", { configurable: true, value: 1200 });
    const scrollHost = document.createElement("div");
    scrollHost.className = "studio-content";
    const host = document.createElement("div");
    scrollHost.appendChild(host);
    document.body.appendChild(scrollHost);
    const items = ref(Array.from({ length: 120 }, (_, index) => ({ id: index + 1 })));
    const app = createApp({
      render: () => h(BoundedVirtualFeed as unknown as Component, {
        className: "test-feed",
        estimateSize: 120,
        itemKey: (item: { id: number }) => item.id,
        items: items.value,
        overscan: 6,
      }, {
        default: ({ item }: { item: { id: number } }) => h("article", String(item.id)),
      }),
    });

    app.mount(host);
    await nextTick();
    await nextTick();

    expect(host.querySelectorAll(".inspiration-virtual-item")).toHaveLength(120);
    scrollHost.scrollTop = 2400;
    scrollHost.dispatchEvent(new Event("scroll"));
    items.value = Array.from({ length: 150 }, (_, index) => ({ id: index + 1 }));
    await nextTick();
    await nextTick();
    await nextTick();

    expect(scrollHost.scrollTop).toBe(2400);
    const rendered = host.querySelectorAll(".inspiration-virtual-item");
    expect(rendered.length).toBeGreaterThan(0);
    expect(rendered.length).toBeLessThan(40);
    app.unmount();
  });
  it("keeps the visible item at the same pixel when cached pages are evicted and restored", async () => {
    const scrollHost = document.createElement("div");
    scrollHost.className = "studio-content";
    const host = document.createElement("div");
    scrollHost.appendChild(host);
    document.body.appendChild(scrollHost);
    Object.defineProperty(scrollHost, "scrollHeight", { configurable: true, value: 36000 });
    Object.defineProperty(scrollHost, "clientHeight", { configurable: true, value: 800 });
    scrollHost.scrollTo = vi.fn((options?: ScrollToOptions | number) => {
      if (typeof options === "object") scrollHost.scrollTop = options.top || 0;
      scrollHost.dispatchEvent(new Event("scroll"));
    });
    vi.spyOn(HTMLElement.prototype, "getBoundingClientRect").mockImplementation(function (this: HTMLElement) {
      const item = this.classList.contains("inspiration-virtual-item");
      const height = item ? 120 : 800;
      const top = this === scrollHost ? 0 : (item ? Number(this.dataset["index"]) * 120 : 0) - scrollHost.scrollTop;
      return { top, bottom: top + height, height, left: 0, right: 1200, width: 1200, x: 0, y: top, toJSON: () => ({}) };
    });
    vi.spyOn(HTMLElement.prototype, "offsetHeight", "get").mockReturnValue(120);
    vi.spyOn(HTMLElement.prototype, "offsetWidth", "get").mockReturnValue(1200);
    const items = ref(Array.from({ length: 300 }, (_, index) => ({ id: index + 1 })));
    const app = createApp({
      render: () => h(BoundedVirtualFeed as unknown as Component, {
        className: "test-feed", estimateSize: 120, itemKey: (item: { id: number }) => item.id,
        items: items.value, preserveAnchor: true,
      }, { default: ({ item }: { item: { id: number } }) => h("article", String(item.id)) }),
    });
    app.mount(host);
    await nextTick();
    await nextTick();
    scrollHost.scrollTop = 24025;
    scrollHost.dispatchEvent(new Event("scroll"));
    await nextTick();
    await nextTick();
    const anchorTop = () => host.querySelector<HTMLElement>('[data-item-key="201"]')?.getBoundingClientRect().top;
    expect(anchorTop()).toBe(-25);
    items.value = Array.from({ length: 300 }, (_, index) => ({ id: index + 31 }));
    await vi.waitFor(() => {
      expect(scrollHost.scrollTop).toBe(20425);
      expect(anchorTop()).toBe(-25);
    });
    items.value = Array.from({ length: 300 }, (_, index) => ({ id: index + 1 }));
    await vi.waitFor(() => {
      expect(scrollHost.scrollTop).toBe(24025);
      expect(anchorTop()).toBe(-25);
    });
    app.unmount();
  });

});
