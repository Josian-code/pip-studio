import { describe, expect, it } from "vitest";

import { buildStickerCreatorQuery, compactQuery } from "./creatorNavigation";

describe("creatorNavigation", () => {
  it("preserves array identities for the single legacy route to block", () => {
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
      first: ["a", "b"],
      number: 0,
      text: "  value  ",
    });
  });

  it("uses the old work solely as material source, not a new sticker planning request", () => {
    expect(
      buildStickerCreatorQuery(
        {
          sourceContentItemId: "34",
          sourceBodyId: "56",
          expectedSourceHash: "a".repeat(64),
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
      sourceContentItemId: "34",
      sourceBodyId: "56",
      expectedSourceHash: "a".repeat(64),
      sourceType: "material",
    });
  });

  it("does not wash an array source identity into a valid first scalar", () => {
    expect(buildStickerCreatorQuery({ sourceContentItemId: ["34", "35"] })).toMatchObject({
      sourceContentItemId: ["34", "35"],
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
