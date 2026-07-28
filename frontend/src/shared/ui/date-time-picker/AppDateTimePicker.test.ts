import { h, nextTick, ref, type Ref } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, type App } from "vue";

import AppDateTimePicker from "./AppDateTimePicker.vue";

interface MountedPicker {
  app: App;
  host: HTMLDivElement;
  value: Ref<string>;
}

const mountedApps: App[] = [];

describe("AppDateTimePicker", () => {
  beforeEach(() => {
    class ResizeObserverStub {
      private readonly callback: ResizeObserverCallback;

      constructor(callback: ResizeObserverCallback) {
        this.callback = callback;
      }

      disconnect() {}
      observe(target: Element) {
        this.callback([{ target } as ResizeObserverEntry], this as unknown as ResizeObserver);
      }
      unobserve() {}
    }

    vi.stubGlobal("ResizeObserver", ResizeObserverStub);
    Element.prototype.scrollIntoView = vi.fn();
    vi.spyOn(Element.prototype, "getBoundingClientRect").mockImplementation(function (this: Element) {
      const element = this as HTMLElement;
      if (element.classList.contains("vue-scroll-picker")) return createRect(0, 0, 72, 224);
      if (element.classList.contains("vue-scroll-picker-layer-selection")) return createRect(0, 96, 72, 32);
      if (element.classList.contains("vue-scroll-picker-item")) {
        const index = Array.from(element.parentElement?.children || []).indexOf(element);
        return createRect(0, index * 32, 72, 32);
      }
      return createRect(0, 0, 180, 34);
    });
  });

  afterEach(() => {
    mountedApps.splice(0).forEach((app) => app.unmount());
    document.body.innerHTML = "";
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });

  it("opens the shared date time picker from the input", async () => {
    const { host } = mountPicker("2026-06-30T00:00:00");

    expect(document.querySelector(".app-date-time-picker-menu")).toBeNull();

    host.querySelector<HTMLElement>('[data-test-id="dp-input"]')?.click();
    await nextTick();
    await new Promise((resolve) => window.setTimeout(resolve, 0));

    expect(document.querySelector(".app-date-time-picker-menu")).not.toBeNull();
  });

  it("renders a complete fixed-width date time value in the trigger", async () => {
    const { host } = mountPicker("2026-06-30T00:00:00");
    await nextTick();

    expect(host.querySelector<HTMLInputElement>('[data-test-id="dp-input"]')?.value).toBe("2026-06-30 00:00:00");
  });

  it("uses wheel time controls and only commits after confirmation", async () => {
    const { host, value } = mountPicker("2026-06-30T08:15:20");
    host.querySelector<HTMLElement>('[data-test-id="dp-input"]')?.click();
    await nextTick();
    await new Promise((resolve) => window.setTimeout(resolve, 0));
    await new Promise((resolve) => window.requestAnimationFrame(resolve));
    await new Promise((resolve) => window.requestAnimationFrame(resolve));

    const wheels = document.querySelectorAll<HTMLElement>(".vue-scroll-picker");
    expect(wheels).toHaveLength(3);
    expect(Array.from(wheels).map((wheel) => wheel.querySelector('[aria-selected="true"]')?.textContent?.trim())).toEqual([
      "08",
      "15",
      "20",
    ]);

    wheels[0]?.dispatchEvent(new WheelEvent("wheel", { bubbles: true, cancelable: true, deltaY: 64 }));
    await nextTick();
    expect(value.value).toBe("2026-06-30T08:15:20");

    document.querySelector<HTMLElement>('[data-test-id="select-button"]')?.click();
    await nextTick();

    expect(value.value).toBe("2026-06-30T09:15:20");
  });

  it("opens the built-in year selection overlay", async () => {
    const { host } = mountPicker("2026-06-30T08:15:20");
    host.querySelector<HTMLElement>('[data-test-id="dp-input"]')?.click();
    await nextTick();
    await new Promise((resolve) => window.setTimeout(resolve, 0));

    const yearToggle = document.querySelector<HTMLElement>('[data-test-id="year-toggle-overlay-0"]');
    yearToggle?.click();
    await nextTick();

    expect(yearToggle?.getAttribute("aria-expanded")).toBe("true");
    expect(document.querySelector(".dp--overlay")).not.toBeNull();
  });
});

function mountPicker(initialValue: string): MountedPicker {
  const host = document.createElement("div");
  const value = ref(initialValue);
  const app = createApp({
    render: () =>
      h(AppDateTimePicker, {
        value: value.value,
        "onUpdate:value": (nextValue: string) => {
          value.value = nextValue;
        },
      }),
  });

  document.body.appendChild(host);
  app.mount(host);
  mountedApps.push(app);

  return { app, host, value };
}

function createRect(left: number, top: number, width: number, height: number): DOMRect {
  return {
    bottom: top + height,
    height,
    left,
    right: left + width,
    top,
    width,
    x: left,
    y: top,
    toJSON: () => ({}),
  };
}
