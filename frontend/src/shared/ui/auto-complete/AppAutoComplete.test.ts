import { createApp, h, nextTick, ref, type App } from "vue";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import AppAutoComplete from "./AppAutoComplete.vue";

let app: App | undefined;
beforeEach(() => {
  vi.stubGlobal("ResizeObserver", class { observe() {} unobserve() {} disconnect() {} });
});
afterEach(() => { app?.unmount(); document.body.innerHTML = ""; vi.unstubAllGlobals(); });

async function settle() {
  await nextTick();
  await new Promise((resolve) => setTimeout(resolve, 20));
}

async function mount(disabled = false) {
  const value = ref("");
  const changed = vi.fn();
  app = createApp({ render: () => h("div", [
    h(AppAutoComplete, { value: value.value, disabled, "aria-label": "主要领域",
      options: [{ value: "科技" }, { value: "教育" }],
      "onUpdate:value": (next: string) => { value.value = next; }, onChange: changed }),
    h("button", { id: "outside" }, "其他区域"),
  ]) });
  app.mount(document.body.appendChild(document.createElement("div")));
  await settle();
  return { value, changed, input: document.querySelector<HTMLInputElement>("input")! };
}

it("keeps suggestions open when the input gains focus or is clicked again, then dismisses outside", async () => {
  const { input } = await mount();
  input.focus();
  await settle();
  expect(input.getAttribute("aria-expanded")).toBe("true");
  expect(document.querySelector(".app-auto-complete-option")?.textContent).toContain("科技");
  input.dispatchEvent(new MouseEvent("pointerdown", { bubbles: true }));
  input.click();
  await settle();
  expect(input.getAttribute("aria-expanded")).toBe("true");
  document.querySelector<HTMLButtonElement>("#outside")!.focus();
  await settle();
  expect(input.getAttribute("aria-expanded")).toBe("false");
});

it("opens from the arrow and selects a suggestion, while retaining custom input", async () => {
  const { input, value, changed } = await mount();
  document.querySelector<HTMLButtonElement>(".app-auto-complete-toggle")!.click();
  await settle();
  expect(input.getAttribute("aria-expanded")).toBe("true");
  document.querySelector<HTMLButtonElement>(".app-auto-complete-option")!.dispatchEvent(new MouseEvent("mousedown", { bubbles: true, cancelable: true }));
  await settle();
  expect(value.value).toBe("科技");
  expect(changed).toHaveBeenCalledWith("科技");
  expect(input.getAttribute("aria-expanded")).toBe("false");
  input.value = "家庭教育与学习方法";
  input.dispatchEvent(new Event("input", { bubbles: true }));
  await settle();
  expect(value.value).toBe("家庭教育与学习方法");
});

it("supports keyboard selection and ignores Enter while composing Chinese text", async () => {
  const { input, value, changed } = await mount();
  input.focus();
  await settle();
  input.dispatchEvent(new KeyboardEvent("keydown", { key: "ArrowDown", bubbles: true, cancelable: true }));
  await settle();
  input.dispatchEvent(new KeyboardEvent("keydown", { key: "Enter", isComposing: true, bubbles: true, cancelable: true }));
  await settle();
  expect(changed).not.toHaveBeenCalled();
  input.dispatchEvent(new KeyboardEvent("keydown", { key: "Enter", bubbles: true, cancelable: true }));
  await settle();
  expect(value.value).toBe("科技");
  expect(input.getAttribute("aria-expanded")).toBe("false");
});

it("does not open disabled inputs", async () => {
  const { input } = await mount(true);
  input.focus();
  document.querySelector<HTMLButtonElement>(".app-auto-complete-toggle")!.click();
  await settle();
  expect(input.getAttribute("aria-expanded")).toBe("false");
});
