import { createApp, h, nextTick, ref, type App } from "vue";
import { afterEach, describe, expect, it } from "vitest";
import AccountTopicKeywordsEditor from "./AccountTopicKeywordsEditor.vue";

let app: App | undefined;
afterEach(() => { app?.unmount(); document.body.innerHTML = ""; });

async function mount(value = "传统维修栏目", disabled = false) {
  const topics = ref(value);
  app = createApp({ render: () => h(AccountTopicKeywordsEditor, {
    value: topics.value, disabled, "onUpdate:value": (value: string) => { topics.value = value; },
  }) });
  app.mount(document.body.appendChild(document.createElement("div")));
  await nextTick();
  return topics;
}
async function enter(value: string) {
  const input = document.querySelector("input")!;
  input.value = value;
  input.dispatchEvent(new Event("input", { bubbles: true }));
  await nextTick();
  input.dispatchEvent(new KeyboardEvent("keydown", { key: "Enter", bubbles: true }));
  await nextTick();
}

describe("account topic keywords", () => {
  it("keeps historical values and supports adding, deduplicating and removing keywords", async () => {
    const topics = await mount();
    expect([...document.querySelectorAll("button")].some((button) => button.textContent === "添加")).toBe(false);
    await enter("家庭烘焙");
    expect(topics.value).toBe("传统维修栏目\n家庭烘焙");
    await enter("家庭烘焙");
    expect(topics.value.split("\n")).toHaveLength(2);
    document.querySelector<HTMLButtonElement>('[aria-label="移除主题 传统维修栏目"]')!.click();
    await nextTick();
    expect(topics.value).toBe("家庭烘焙");
  });

  it("does not truncate stored topics or silently exceed the saved contract", async () => {
    const initial = Array.from({ length: 50 }, (_, i) => `topic-${i}`).join("\n");
    const topics = await mount(initial);
    await enter("new-topic");
    expect(topics.value).toBe(initial);
    expect(document.querySelector('[role="alert"]')?.textContent).toContain("最多 50 个");
  });

  it("keeps readonly values unchanged", async () => {
    const topics = await mount("历史栏目", true);
    document.querySelector<HTMLButtonElement>('[aria-label="移除主题 历史栏目"]')!.click();
    expect(topics.value).toBe("历史栏目");
    expect(document.querySelector<HTMLInputElement>("input")!.disabled).toBe(true);
  });

  it("does not submit a keyword while the user is confirming Chinese input", async () => {
    const topics = await mount("");
    const input = document.querySelector("input")!;
    input.value = "家庭烘焙";
    input.dispatchEvent(new Event("input", { bubbles: true }));
    await nextTick();
    input.dispatchEvent(new KeyboardEvent("keydown", { key: "Enter", isComposing: true, bubbles: true }));
    await nextTick();
    expect(topics.value).toBe("");
    await enter("家庭烘焙");
    expect(topics.value).toBe("家庭烘焙");
  });
});
