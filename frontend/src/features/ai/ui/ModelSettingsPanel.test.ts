import { createApp, h, nextTick, type App } from "vue";
import { afterEach, describe, expect, it } from "vitest";

import ModelSettingsPanel from "./ModelSettingsPanel.vue";

describe("ModelSettingsPanel model type tabs", () => {
  let app: App | null = null;

  afterEach(() => {
    app?.unmount();
    app = null;
    document.body.innerHTML = "";
  });

  it("renders model types at the workspace top and emits route changes", async () => {
    const events: string[] = [];
    const host = document.createElement("div");
    app = createApp({
      render: () =>
        h(ModelSettingsPanel, {
          imageProfiles: [],
          initialModelType: "llm",
          llmProfiles: [],
          onChangeModelType: (modelType: string) => events.push(modelType),
        }),
    });
    document.body.appendChild(host);
    app.mount(host);

    const tabs = Array.from(host.querySelectorAll<HTMLButtonElement>(".model-settings-tabs button"));
    expect(tabs.map((tab) => tab.textContent?.trim())).toEqual(["文本模型", "图片模型", "视频模型", "音频模型"]);
    expect(tabs[0]?.classList.contains("active")).toBe(true);
    expect(tabs[0]?.getAttribute("aria-current")).toBe("page");

    tabs[1]?.click();
    await nextTick();

    expect(events).toEqual(["image"]);
    expect(tabs[1]?.classList.contains("active")).toBe(true);
    expect(host.textContent).toContain("添加图片模型");
  });
});
