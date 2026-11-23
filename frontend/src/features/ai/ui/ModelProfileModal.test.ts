import { createApp, h, nextTick, ref } from "vue";
import { describe, expect, it } from "vitest";
import ModelProfileModal from "./ModelProfileModal.vue";
import { providerForProfile, type ModelProviderPreset } from "../config";

describe("后台厂商目录驱动个人模型配置", () => {
  const first: ModelProviderPreset = {
    type: "llm",
    key: "original",
    label: "甲厂商",
    icon: "/first.png",
    protocol: "openai",
    apiFormat: "openai",
    baseUrl: "https://example.org/v1",
    websiteUrl: "",
    model: "demo",
    fields: ["apiKey"],
  };
  const second: ModelProviderPreset = {
    ...first,
    key: "other",
    label: "乙厂商",
    icon: "/second.png",
    fields: ["apiKey", "model"],
  };

  it("keeps the chosen provider after editing its URL, without guessing between identical legacy endpoints", () => {
    expect(
      providerForProfile([first, second], "llm", { presetKey: second.key, baseUrl: "https://changed.example" })
    ).toEqual(second);
    expect(providerForProfile([first, second], "llm", { provider: "openai", baseUrl: first.baseUrl })).toBeUndefined();
  });

  it("shows the fields returned for the chosen provider, including changes to the catalog", async () => {
    const providers = ref([first, second]);
    const selected = ref(first.key);
    const root = document.createElement("div");
    document.body.appendChild(root);
    const app = createApp({
      render: () =>
        h(ModelProfileModal, {
          open: true,
          modal: { type: "llm", profile: {} },
          providerPresets: providers.value,
          selectedProviderPresetKey: selected.value,
          onSelectProviderPreset: (row: ModelProviderPreset) => {
            selected.value = row.key;
          },
        }),
    });
    app.mount(root);
    try {
      await nextTick();
      const panel = () => document.querySelector(".model-profile-config-panel")?.textContent || "";
      expect(panel()).toContain("API Key");
      expect(panel()).not.toContain("模型名称");
      document.querySelectorAll<HTMLButtonElement>(".model-provider-preset")[1]?.click();
      await nextTick();
      expect(panel()).toContain("模型名称");
      providers.value = [first, { ...second, fields: ["apiKey", "websiteUrl"] }];
      await nextTick();
      expect(panel()).toContain("官网链接");
      expect(panel()).not.toContain("模型名称");
    } finally {
      app.unmount();
      root.remove();
    }
  });
});
