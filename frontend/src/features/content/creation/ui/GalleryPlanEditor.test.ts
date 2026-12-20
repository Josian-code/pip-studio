import { describe, expect, it } from "vitest";
import { createApp, h, nextTick, ref } from "vue";
import type { CreativeBriefInput, CreativeGalleryPlan } from "../api/creative-brief.api";
import { creativeInputStepIssue } from "../model/creative-input-steps";
import GalleryPlanEditor from "./GalleryPlanEditor.vue";

describe("逐图文案", () => {
  it("缩减张数时保留超出范围的文字，移回后可继续，标题和配文不随图片移动", async () => {
    const plan = ref<CreativeGalleryPlan | null>({ title: "夜读", caption: "仅总馆", pages: ["问题", "", "例外"] });
    const count = ref(3);
    const root = document.createElement("div");
    const app = createApp(() => h(GalleryPlanEditor, {
      count: count.value, value: plan.value, "onUpdate:value": (value) => { plan.value = value; },
    }));
    app.mount(root);
    try {
      count.value = 2;
      await nextTick();
      expect(root.querySelector('[role="alert"]')?.textContent).toContain("超出");
      root.querySelector<HTMLButtonElement>('[aria-label="上移图 3"]')!.click();
      await nextTick();
      expect(plan.value).toEqual({ title: "夜读", caption: "仅总馆", pages: ["问题", "例外", ""] });
      expect(root.querySelector('[role="alert"]')).toBeNull();
      const page = root.querySelector<HTMLInputElement>('[aria-label="第 2 张图的文案"]')!;
      page.value = "分馆时间不变";
      page.dispatchEvent(new Event("input", { bubbles: true }));
      await nextTick();
      expect(plan.value?.pages).toEqual(["问题", "分馆时间不变"]);
    } finally {
      app.unmount();
    }
  });

  it("超出张数时阻止付费生成，独立创作仍可进入", () => {
    const input: CreativeBriefInput = {
      entry: "creation", creationMode: "social", creationMethod: "inspiration", accountId: "1",
      contentType: "image", sources: [], intent: "周五夜读",
      requirements: { imageCount: 1, galleryPlan: { pages: ["问题", "例外"] } },
    };
    expect(creativeInputStepIssue(input, 3)).toContain("超出");
    expect(creativeInputStepIssue({ ...input, creationMethod: "independent" }, 3)).toBe("");
    expect(creativeInputStepIssue({ ...input, requirements: { ...input.requirements, imageCount: 2 } }, 3)).toBe("");
    const inherited = { ...input, requirements: { galleryPlan: input.requirements?.galleryPlan ?? null } };
    expect(creativeInputStepIssue(inherited, 3, 1)).toContain("超出");
    expect(creativeInputStepIssue(inherited, 3, 2)).toBe("");
    expect(creativeInputStepIssue({ ...input, creationMethod: "independent" }, 3, 1)).toBe("");
  });
});
