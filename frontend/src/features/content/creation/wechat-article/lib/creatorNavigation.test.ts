import { describe, expect, it } from "vitest";

import { buildStickerCreatorQuery, compactQuery } from "./creatorNavigation";

describe("creatorNavigation", () => {
  it("compacts query values while preserving the first array item", () => {
    expect(
      compactQuery({
        empty: "",
        first: ["a", "b"],
        nil: null,
        number: 0,
        text: "  value  ",
        whitespace: "   ",
      })
    ).toEqual({
      first: "a",
      number: 0,
      text: "  value  ",
    });
  });

  it("builds hotspot source query and keeps source content context", () => {
    expect(
      buildStickerCreatorQuery(
        {
          sourceContentItemId: "content-1",
          taskId: "task-1",
        },
        {
          hotspotId: "form-hotspot",
          hotspotTitle: "表单热点",
          sourceType: "hotspot",
        },
        {
          displayTitle: "热点展示标题",
          id: "hotspot-1",
        }
      )
    ).toEqual({
      hotspot: "热点展示标题",
      hotspotId: "hotspot-1",
      sourceContentItemId: "content-1",
      sourceType: "hotspot",
    });
  });

  it("builds title source query from form values with route fallback", () => {
    expect(
      buildStickerCreatorQuery(
        {
          keyPoints: "路由要点",
          sourceType: "title",
          title: "路由标题",
        },
        {
          customTitle: "表单标题",
          keywords: "表单要点",
        }
      )
    ).toEqual({
      keyPoints: "表单要点",
      sourceType: "title",
      title: "表单标题",
    });
  });

  it("builds link source query from form values with route fallback", () => {
    expect(
      buildStickerCreatorQuery(
        {
          sourceType: "link",
          sourceUrl: "https://route.example",
          summary: "路由摘要",
          title: "路由标题",
        },
        {
          sourceExcerptManual: "表单摘要",
          sourceUrl: "https://form.example",
        }
      )
    ).toEqual({
      sourceType: "link",
      sourceUrl: "https://form.example",
      summary: "表单摘要",
      title: "路由标题",
    });
  });
});
