import { createApp, defineComponent, h, type App } from "vue";
import { afterEach, describe, expect, it, vi } from "vitest";

import { useDelayedSubscriptionRead } from "./useDelayedSubscriptionRead";

let app: App | undefined;

afterEach(() => {
  app?.unmount();
  app = undefined;
  document.body.innerHTML = "";
  vi.useRealTimers();
});

describe("delayed subscription read", () => {
  it("marks after a sustained hover, cancels on leave and skips duplicates", () => {
    vi.useFakeTimers();
    const onRead = vi.fn();
    const item = { itemId: 501, unread: true };
    const host = document.createElement("div");
    document.body.appendChild(host);
    app = createApp(defineComponent({
      setup() {
        const { cancelRead, scheduleRead } = useDelayedSubscriptionRead(onRead);
        return () => h("article", {
          onMouseenter: () => scheduleRead(item),
          onMouseleave: cancelRead,
        });
      },
    }));
    app.mount(host);
    const card = host.querySelector("article")!;

    card.dispatchEvent(new MouseEvent("mouseenter"));
    vi.advanceTimersByTime(799);
    expect(onRead).not.toHaveBeenCalled();
    card.dispatchEvent(new MouseEvent("mouseleave"));
    vi.advanceTimersByTime(1);
    expect(onRead).not.toHaveBeenCalled();

    card.dispatchEvent(new MouseEvent("mouseenter"));
    vi.advanceTimersByTime(800);
    card.dispatchEvent(new MouseEvent("mouseenter"));
    vi.advanceTimersByTime(800);
    expect(onRead).toHaveBeenCalledOnce();
  });

  it("ignores already-read and preview items", () => {
    vi.useFakeTimers();
    const onRead = vi.fn();
    const host = document.createElement("div");
    document.body.appendChild(host);
    app = createApp(defineComponent({
      setup() {
        const { scheduleRead } = useDelayedSubscriptionRead(onRead);
        return () => h("article", {
          onMouseenter: () => {
            scheduleRead({ itemId: 1, unread: false });
            scheduleRead({ itemId: "preview-0", unread: true });
          },
        });
      },
    }));
    app.mount(host);
    host.querySelector("article")?.dispatchEvent(new MouseEvent("mouseenter"));
    vi.advanceTimersByTime(1000);

    expect(onRead).not.toHaveBeenCalled();
  });
});
