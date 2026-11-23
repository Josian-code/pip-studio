import { describe, expect, it } from "vitest";
import { ARTICLE_WRITING_OPTIONS, articleWritingValue, isLegacyLengthPreset } from "./articleWriting";
import { composeNotesWithTailConfig, parseTailConfigFromNotes } from "./accountTail";
import { ARTICLE_WRITING_OPTIONS as adminOptions } from "../../../../../web-admin/apps/web-antd/src/features/account/lib/article-writing";
import { parseTailConfigFromNotes as adminTail } from "../../../../../web-admin/apps/web-antd/src/features/account/lib/account-tail";

describe("creation defaults shared semantics", () => {
  it("keeps front and admin writing choices aligned and combines only distinct legacy values", () => {
    expect(ARTICLE_WRITING_OPTIONS).toEqual(adminOptions);
    expect(articleWritingValue("案例讲解", "案例讲解")).toBe("案例讲解");
    expect(articleWritingValue("案例讲解", "结论先行")).toBe("案例讲解；结论先行");
    expect(articleWritingValue("", "")).toBe("");
    expect(isLegacyLengthPreset("深入分析")).toBe(true);
    expect(isLegacyLengthPreset("重点详写、背景简写")).toBe(false);
  });
  it("editing an ending preserves body, legacy directives and unknown free text", () => {
    const raw = "创作设置：字数：1200\n只用实际案例\n文末关注提示：仅活动期间\n自动追加关注提示: 关\n文末风险提示：自动";
    const parsed = parseTailConfigFromNotes(raw);
    expect(adminTail(raw)).toEqual(parsed);
    const next = composeNotesWithTailConfig(parsed.cleanedNotes, { ...parsed.config, followEnabled: true, followText: "关注装修指南" });
    expect(next).toContain("只用实际案例");
    expect(next).toContain("字数：1200");
    expect(next).toContain("仅活动期间");
    expect(parseTailConfigFromNotes(next).config).toMatchObject({ followEnabled: true, followText: "关注装修指南", riskMode: "auto" });
    expect(next.match(/自动追加关注提示/g)).toHaveLength(1);
  });
});
