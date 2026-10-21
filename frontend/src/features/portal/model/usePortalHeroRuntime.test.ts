import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { mountPortalHeroRuntime } from "./usePortalHeroRuntime";

type Animation = {
  target: { progress: number };
  vars: { onUpdate: () => void; scrollTrigger?: Record<string, unknown> };
  kill: ReturnType<typeof vi.fn>;
};

const { animations } = vi.hoisted(() => ({ animations: [] as Animation[] }));

vi.mock("gsap", () => ({
  gsap: {
    registerPlugin: vi.fn(),
    fromTo: (target: Animation["target"], _from: unknown, vars: Animation["vars"]) => {
      const animation = { target, vars, kill: vi.fn() };
      animations.push(animation);
      return animation;
    },
    to: (target: Animation["target"], vars: Animation["vars"]) => {
      const animation = { target, vars, kill: vi.fn() };
      animations.push(animation);
      return animation;
    },
  },
}));
vi.mock("gsap/ScrollTrigger", () => ({ ScrollTrigger: {} }));
vi.mock("wheel-gestures", () => ({
  default: () => ({ observe: () => vi.fn(), on: () => vi.fn() }),
}));

describe("portal hero motion", () => {
  let cleanup: () => void;
  let root: HTMLElement;

  function pointer(type: string, clientX: number, clientY = 100, pointerType = "touch"): void {
    root.querySelector("#heroCards")!.dispatchEvent(
      Object.assign(new MouseEvent(type, { bubbles: true, cancelable: true, button: 0, clientX, clientY }), {
        pointerType,
        pointerId: 1,
      })
    );
  }

  function flushFrame(): void {
    vi.advanceTimersByTime(20);
  }

  beforeEach(() => {
    animations.length = 0;
    vi.useFakeTimers();
    Object.defineProperty(window, "innerWidth", { configurable: true, value: 1440 });
    Object.defineProperty(window, "innerHeight", { configurable: true, value: 900 });
    Object.defineProperty(window, "scrollY", { configurable: true, value: 0 });
    document.body.innerHTML = `<div id="root"><section id="hero"><div class="hero-sticky">
      <div id="heroCopy"></div><div id="heroStage"><div id="heroCards">
        ${Array.from({ length: 7 }, () => '<article class="hero-card"></article>').join("")}
      </div></div><div id="heroSlogan"></div></div></section></div>`;
    root = document.getElementById("root")!;
    const cards = root.querySelector<HTMLElement>("#heroCards")!;
    let captured = false;
    cards.setPointerCapture = vi.fn(() => {
      captured = true;
    });
    cards.hasPointerCapture = vi.fn(() => captured);
    cards.releasePointerCapture = vi.fn(() => {
      captured = false;
    });
    const sticky = root.querySelector<HTMLElement>(".hero-sticky")!;
    Object.defineProperty(sticky, "clientHeight", { value: 900 });
    cleanup = mountPortalHeroRuntime(root, { matches: false } as MediaQueryList);
  });

  afterEach(() => {
    cleanup();
    vi.restoreAllMocks();
    vi.useRealTimers();
    document.body.innerHTML = "";
  });

  it("keeps both canvases fixed while the outer transform reaches the final detail size", () => {
    const scroll = animations[0]!;
    const entrance = animations[1]!;
    entrance.target.progress = 1;
    entrance.vars.onUpdate();
    const activeCard = root.querySelector<HTMLElement>(".is-active-card")!;
    const setProperty = vi.spyOn(activeCard.style, "setProperty");
    const initialWidth = activeCard.style.getPropertyValue("--card-w");
    const initialHeight = activeCard.style.getPropertyValue("--card-h");

    for (const progress of [0.1, 0.4, 0.65, 0.9, 1]) {
      scroll.target.progress = progress;
      scroll.vars.onUpdate();
    }

    expect(
      setProperty.mock.calls.some(([name]) => ["--card-w", "--card-h", "--detail-w", "--detail-h"].includes(name))
    ).toBe(false);
    expect(activeCard.style.getPropertyValue("--card-w")).toBe(initialWidth);
    expect(activeCard.style.getPropertyValue("--card-h")).toBe(initialHeight);
    const scale = activeCard.style.transform.match(/scale\(([^,]+), ([^)]+)\)/)!;
    expect(Number(scale[1]) * Number(activeCard.style.getPropertyValue("--detail-layout-scale-x"))).toBeCloseTo(1);
    expect(Number(scale[2]) * Number(activeCard.style.getPropertyValue("--detail-layout-scale-y"))).toBeCloseTo(1);
    expect(scroll.vars.scrollTrigger).not.toHaveProperty("onLeave");
    expect(scroll.vars.scrollTrigger).not.toHaveProperty("onLeaveBack");
  });

  it("continues the entrance from its current pose when scrolling begins", () => {
    const scroll = animations[0]!;
    const entrance = animations[1]!;
    entrance.target.progress = 0.2;
    entrance.vars.onUpdate();
    const sideCard = root.querySelectorAll<HTMLElement>(".hero-card")[2]!;
    const opacityBeforeScroll = Number(sideCard.style.opacity);

    Object.defineProperty(window, "scrollY", { configurable: true, value: 30 });
    scroll.target.progress = 0.06;
    scroll.vars.onUpdate();

    expect(entrance.target.progress).toBe(0.2);
    expect(Number(sideCard.style.opacity)).toBeGreaterThan(0);
    expect(Number(sideCard.style.opacity)).toBeLessThanOrEqual(opacityBeforeScroll);
    entrance.target.progress = 1;
    entrance.vars.onUpdate();
    expect(Number(sideCard.style.opacity)).toBeCloseTo(0.94);
  });

  it("preserves the mobile detail canvas minimum height after expansion", () => {
    Object.defineProperty(window, "innerWidth", { configurable: true, value: 390 });
    Object.defineProperty(window, "innerHeight", { configurable: true, value: 844 });
    window.dispatchEvent(new Event("resize"));
    animations[1]!.target.progress = 1;
    const scroll = animations.at(-1)!;
    scroll.target.progress = 1;
    scroll.vars.onUpdate();

    const activeCard = root.querySelector<HTMLElement>(".is-active-card")!;
    const scale = activeCard.style.transform.match(/scale\(([^,]+), ([^)]+)\)/)!;
    const initialHeightPx = (Number.parseFloat(activeCard.style.getPropertyValue("--card-h")) * 844) / 100;
    expect(initialHeightPx * Number(scale[2])).toBeCloseTo(390);
    expect(activeCard.style.getPropertyValue("--detail-h")).toBe("390px");
  });

  it("waits for horizontal intent during entrance and cancels pending work on cleanup", () => {
    const entrance = animations[1]!;
    entrance.target.progress = 0.2;
    entrance.vars.onUpdate();
    const sideCard = root.querySelectorAll<HTMLElement>(".hero-card")[2]!;
    expect(Number(sideCard.style.opacity)).toBeLessThan(1);
    const cards = root.querySelector<HTMLElement>("#heroCards")!;
    const requestFrame = vi.spyOn(window, "requestAnimationFrame").mockReturnValue(17);
    const cancelFrame = vi.spyOn(window, "cancelAnimationFrame");

    pointer("pointerdown", 600, 100, "mouse");
    expect(entrance.kill).not.toHaveBeenCalled();
    expect(requestFrame).not.toHaveBeenCalled();
    pointer("pointermove", 610, 100, "mouse");

    expect(entrance.kill).toHaveBeenCalledOnce();
    expect(requestFrame).toHaveBeenCalledOnce();
    requestFrame.mock.calls[0]![0](0);
    expect(Number(sideCard.style.opacity)).toBe(1);

    pointer("pointermove", 620, 100, "mouse");
    cleanup();
    expect(cancelFrame).toHaveBeenCalledWith(17);
    expect(animations[0]!.kill).toHaveBeenCalledOnce();
    expect(entrance.kill).toHaveBeenCalledTimes(2);
    expect(cards.releasePointerCapture).toHaveBeenCalledWith(1);
    expect(root.classList.contains("is-dragging")).toBe(false);
    requestFrame.mockClear();
    pointer("pointermove", 630, 100, "mouse");
    expect(requestFrame).not.toHaveBeenCalled();
  });

  it("keeps the expanded pose during a vertical touch gesture", () => {
    animations[1]!.target.progress = 1;
    const scroll = animations[0]!;
    scroll.target.progress = 0.4;
    scroll.vars.onUpdate();
    const active = root.querySelector<HTMLElement>(".is-active-card")!;
    const initialTransform = active.style.transform;
    const cards = root.querySelector<HTMLElement>("#heroCards")!;

    pointer("pointerdown", 600);
    flushFrame();
    expect(active.style.transform).toBe(initialTransform);
    pointer("pointermove", 602, 130);
    flushFrame();
    expect(active.style.transform).toBe(initialTransform);
    expect(root.classList.contains("is-dragging")).toBe(false);
    expect(cards.setPointerCapture).not.toHaveBeenCalled();

    pointer("pointercancel", 602, 130);
    pointer("pointerdown", 600);
    pointer("pointermove", 400);
    expect(root.classList.contains("is-dragging")).toBe(true);
  });

  it.each(["mouse", "touch"])("navigates after a horizontal %s drag", (pointerType) => {
    animations[1]!.target.progress = 1;
    animations[1]!.vars.onUpdate();
    pointer("pointerdown", 600, 100, pointerType);
    pointer("pointermove", 400, 102, pointerType);
    flushFrame();
    pointer("pointerup", 400, 102, pointerType);
    flushFrame();

    expect(root.querySelector(".is-active-card")).toBe(root.querySelectorAll(".hero-card")[4]);
    expect(root.classList.contains("is-dragging")).toBe(false);
    expect(root.querySelector<HTMLElement>("#heroCards")!.hasPointerCapture(1)).toBe(false);
  });

  it.each(["pointercancel", "lostpointercapture"])("does not navigate on %s and clears the gesture", (cancelType) => {
    animations[1]!.target.progress = 1;
    animations[1]!.vars.onUpdate();
    const originalActive = root.querySelector(".is-active-card");
    pointer("pointerdown", 600);
    pointer("pointermove", 400);
    flushFrame();
    pointer(cancelType, 400);
    flushFrame();

    expect(root.querySelector(".is-active-card")).toBe(originalActive);
    expect(root.classList.contains("is-dragging")).toBe(false);
    expect(root.querySelector<HTMLElement>("#heroCards")!.hasPointerCapture(1)).toBe(false);
    pointer("pointerdown", 600);
    pointer("pointermove", 400);
    pointer("pointerup", 400);
    flushFrame();
    expect(root.querySelector(".is-active-card")).toBe(root.querySelectorAll(".hero-card")[4]);
  });
});
