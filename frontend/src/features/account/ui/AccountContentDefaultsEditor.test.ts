import { createApp, h, nextTick, ref } from "vue";
import { expect, it, vi } from "vitest";
import type { AccountContentDefaults, AccountProfileSnapshot } from "../api";
import AccountContentDefaultsEditor from "./AccountContentDefaultsEditor.vue";

it("follows platform forms and their changes while preserving hidden defaults", async () => {
  const snapshot = ref<AccountProfileSnapshot>({
    workspaceId: "1", accountId: "2", identityVersion: 1, profileVersion: 1,
    schemaVersion: 3, source: "userConfirmed", preferredContentTypes: [],
    platformDeclaredContentTypes: ["image"],
    platformContentDefaults: { image: { canvas: { mode: "ratio", ratioWidth: 16, ratioHeight: 9 }, imageCount: 3 }, article: { targetWords: 800 } },
    profile: { positioning: "", domain: "", topics: [], audience: "", languageTag: "",
      writingPersona: "", writingStyle: "", visualStyle: "",
      constraints: { tone: "", notes: "", avoidTerms: [], mustPreserve: [] } },
  });
  const value = ref<AccountContentDefaults>({ image: { imageCount: 5 }, video: { durationSeconds: 90 } });
  const host = document.body.appendChild(document.createElement("div"));
  const app = createApp({ render: () => h(AccountContentDefaultsEditor, {
    snapshot: snapshot.value, value: value.value,
    "onUpdate:value": (next: AccountContentDefaults) => { value.value = next; },
  }) });
  app.mount(host);
  try {
    await nextTick();
    expect(host.textContent).toContain("生成张数");
    expect(host.textContent).not.toContain("文章篇幅（字）");
    expect(host.textContent).not.toContain("目标时长");
    const count = host.querySelector<HTMLInputElement>('input[aria-label="生成张数"]')!;
    expect(count.value).toBe("5");
    expect(host.querySelector<HTMLInputElement>('input[aria-label="宽比例"]')?.value).toBe("16");
    count.value = "3";
    count.dispatchEvent(new Event("input", { bubbles: true }));
    await nextTick();
    expect(value.value).toEqual({ image: { imageCount: 3 }, video: { durationSeconds: 90 } });
    [...host.querySelectorAll("button")].find((button) => button.textContent === "恢复默认规格")!.click();
    await nextTick();
    const dialog = document.querySelector('[role="dialog"]')!;
    [...dialog.querySelectorAll("button")].find((button) => button.textContent === "恢复默认")!.click();
    await nextTick();
    expect(value.value).toEqual({ video: { durationSeconds: 90 } });
    expect(host.querySelector<HTMLInputElement>('input[aria-label="生成张数"]')?.value).toBe("3");
    snapshot.value.platformDeclaredContentTypes = ["article"];
    await nextTick();
    expect(host.textContent).toContain("文章篇幅（字）");
    expect(host.textContent).not.toContain("生成张数");
    snapshot.value.platformDeclaredContentTypes = [];
    await nextTick();
    expect(host.textContent).toContain("平台尚未配置支持的内容形式");
    expect(host.querySelector("input")).toBeNull();
    expect(value.value.video?.durationSeconds).toBe(90);
  } finally {
    app.unmount();
    host.remove();
  }
});

it("shows all video defaults without a disclosure or creating account overrides", async () => {
  const changed = vi.fn();
  const snapshot: AccountProfileSnapshot = {
    workspaceId: "1", accountId: "", identityVersion: 0, profileVersion: 0, schemaVersion: 3, source: null,
    platformDeclaredContentTypes: ["video"],
    platformContentDefaults: { video: { canvas: { mode: "ratio", ratioWidth: 16, ratioHeight: 9 }, durationSeconds: 60, resolution: "1080p", frameRate: 30, subtitles: false } },
    profile: { positioning: "", domain: "", topics: [], audience: "", languageTag: "", writingPersona: "",
      writingStyle: "", visualStyle: "", constraints: { tone: "", notes: "", avoidTerms: [], mustPreserve: [] } },
  };
  const host = document.body.appendChild(document.createElement("div"));
  const app = createApp({ render: () => h(AccountContentDefaultsEditor, { snapshot, value: {}, "onUpdate:value": changed }) });
  app.mount(host);
  try {
    await nextTick();
    expect(host.querySelector("details")).toBeNull();
    expect(host.querySelector<HTMLInputElement>('input[aria-label="帧率"]')?.value).toBe("30");
    expect(host.querySelector('[aria-label="字幕"]')?.textContent).toContain("不需要字幕");
    expect(host.querySelector<HTMLInputElement>('input[aria-label="目标时长（秒）"]')?.readOnly).toBe(false);
    expect(host.textContent).not.toContain("继承");
    expect(host.textContent).not.toContain("自定义");
    expect(changed).not.toHaveBeenCalled();
  } finally { app.unmount(); host.remove(); }
});
