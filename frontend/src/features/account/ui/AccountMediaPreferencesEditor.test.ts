import { createApp, h, nextTick, ref } from "vue";
import { expect, it, vi } from "vitest";
import type { AccountMediaPreferences } from "../api/account-profile.api";
import AccountMediaPreferencesEditor from "./AccountMediaPreferencesEditor.vue";

it("shows only declared media while preserving hidden historical preferences when editing", async () => {
  const value = ref<AccountMediaPreferences>({
    text: { structure: "历史结构" }, image: { style: "自然摄影" },
    video: { pace: "历史节奏" }, code: { languages: ["Java"] },
  });
  const host = document.body.appendChild(document.createElement("div"));
  const app = createApp({ render: () => h(AccountMediaPreferencesEditor, {
    value: value.value, types: ["image"], "onUpdate:value": (next: AccountMediaPreferences) => { value.value = next; },
  }) });
  app.mount(host);
  try {
    await nextTick();
    expect(host.textContent).toContain("图片与贴图");
    expect(host.textContent).not.toContain("文字与图文");
    expect(host.textContent).not.toContain("代码与技术内容");
    const input = host.querySelector("input")!;
    input.value = "水彩手绘";
    input.dispatchEvent(new Event("input", { bubbles: true }));
    await nextTick();
    expect(value.value).toEqual({
      text: { structure: "历史结构" }, image: { style: "水彩手绘" },
      video: { pace: "历史节奏" }, code: { languages: ["Java"] },
    });
  } finally {
    app.unmount();
    host.remove();
  }
});

it("shows empty preference fields immediately without creating overrides, and removes cleared values", async () => {
  const value = ref<AccountMediaPreferences>({});
  const changed = vi.fn((next: AccountMediaPreferences) => { value.value = next; });
  const host = document.body.appendChild(document.createElement("div"));
  const app = createApp({ render: () => h(AccountMediaPreferencesEditor, {
    value: value.value, types: ["article", "image"], "onUpdate:value": changed,
  }) });
  app.mount(host);
  try {
    await nextTick();
    expect(host.querySelector('[role="switch"]')).toBeNull();
    expect(host.querySelector('input[aria-label="内容结构"]')).not.toBeNull();
    const input = host.querySelector<HTMLInputElement>('input[aria-label="画面风格"]')!;
    expect(input).not.toBeNull();
    expect(changed).not.toHaveBeenCalled();
    expect(value.value).toEqual({});
    input.value = "水彩手绘";
    input.dispatchEvent(new Event("input", { bubbles: true }));
    await nextTick();
    expect(value.value).toEqual({ image: { style: "水彩手绘" } });
    input.value = "";
    input.dispatchEvent(new Event("input", { bubbles: true }));
    await nextTick();
    expect(value.value).toEqual({});
  } finally { app.unmount(); host.remove(); }
});
