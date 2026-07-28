import { describe, expect, it } from "vitest";

import { buildPublishSubmitFormData, resolvePublishCoverFile } from "./publishSubmitPayload";

describe("publishSubmitPayload", () => {
  it("keeps publish field names and values unchanged", () => {
    const formData = buildPublishSubmitFormData({ title: "标题", summary: "摘要" });

    expect(Array.from(formData.keys())).toEqual(["title", "summary"]);
    expect(formData.get("title")).toBe("标题");
    expect(formData.get("summary")).toBe("摘要");
  });

  it("uses originFileObj as the coverFile payload when present", () => {
    const file = new File(["cover"], "cover.png", { type: "image/png" });
    const formData = buildPublishSubmitFormData({ title: "标题", summary: "摘要" }, [{ originFileObj: file }]);

    expect(Array.from(formData.keys())).toEqual(["title", "summary", "coverFile"]);
    expect(formData.get("coverFile")).toBe(file);
  });

  it("falls back to the first cover file list item", () => {
    const file = new File(["cover"], "cover.png", { type: "image/png" });

    expect(resolvePublishCoverFile([file])).toBe(file);
    expect(resolvePublishCoverFile([])).toBeNull();
  });
});
