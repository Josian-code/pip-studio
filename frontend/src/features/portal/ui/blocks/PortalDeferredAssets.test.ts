import { createApp, h, nextTick, type App } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { portalAbilityCards, portalToolGroups, portalWorkbenchTabs } from "../../config/portal-content";
import PortalAbilityCard from "./PortalAbilityCard.vue";
import PortalToolsSection from "./PortalToolsSection.vue";
import PortalWorkbenchSection from "./PortalWorkbenchSection.vue";

describe("portal deferred backgrounds", () => {
  let app: App | undefined;
  let host: HTMLDivElement;
  const observers = new Map<Element, IntersectionObserverCallback>();
  const disconnect = vi.fn();

  beforeEach(() => {
    observers.clear();
    disconnect.mockClear();
    vi.stubGlobal(
      "IntersectionObserver",
      class {
        constructor(
          private callback: IntersectionObserverCallback,
          options: IntersectionObserverInit
        ) {
          expect(options.rootMargin).toBe("400px");
        }
        observe(target: Element) {
          observers.set(target, this.callback);
        }
        disconnect = disconnect;
      }
    );
    host = document.createElement("div");
    document.body.append(host);
  });

  afterEach(() => {
    app?.unmount();
    host.remove();
    vi.unstubAllGlobals();
  });

  async function mountSections() {
    app = createApp({
      render: () =>
        h("div", [
          h(PortalAbilityCard, { card: portalAbilityCards[0]! }),
          h(PortalWorkbenchSection),
          h(PortalToolsSection),
        ]),
    });
    app.mount(host);
    await nextTick();
  }

  function enter(target: Element, isIntersecting: boolean) {
    observers.get(target)!([{ isIntersecting, target } as IntersectionObserverEntry], {} as IntersectionObserver);
  }

  function loadedBackgrounds() {
    return Array.from(host.querySelectorAll("[style]")).filter((element) =>
      element.getAttribute("style")?.includes("url(")
    );
  }

  it("keeps sections measurable, delays image URLs, and retains them after scrolling away", async () => {
    await mountSections();
    expect(host.querySelectorAll(".tool-card")).toHaveLength(12);
    expect(host.querySelector(".workbench-shell")).not.toBeNull();
    expect(loadedBackgrounds()).toHaveLength(0);
    expect(observers.size).toBe(3);

    for (const target of observers.keys()) enter(target, false);
    await nextTick();
    expect(loadedBackgrounds()).toHaveLength(0);

    for (const target of observers.keys()) enter(target, true);
    await nextTick();
    expect(loadedBackgrounds()).toHaveLength(14);
    expect(disconnect).toHaveBeenCalledTimes(3);

    for (const target of observers.keys()) enter(target, false);
    await nextTick();
    expect(loadedBackgrounds()).toHaveLength(14);

    (host.querySelectorAll(".workbench-tab")[1] as HTMLButtonElement).click();
    (host.querySelectorAll(".tool-cat")[1] as HTMLButtonElement).click();
    await nextTick();
    expect(host.querySelector(".workbench-shell")?.getAttribute("style")).toContain(portalWorkbenchTabs[1]!.asset);
    expect(host.querySelector(".tool-card")?.getAttribute("style")).toContain(portalToolGroups[1]!.cards[0]!.asset);
  });

  it("loads backgrounds when IntersectionObserver is unavailable", async () => {
    Reflect.deleteProperty(window, "IntersectionObserver");
    await mountSections();
    expect(loadedBackgrounds()).toHaveLength(14);
  });
});
