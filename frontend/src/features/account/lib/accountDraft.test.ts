import { describe, expect, it } from "vitest";
import { accountDraftDifferences, mergeAccountDraft } from "./accountDraft";

describe("account version conflict drafts", () => {
  it("applies only edited fields and keeps remote changes in other fields", () => {
    const base = { name: "账号", audience: "读者", constraints: { tone: "自然", avoidTerms: ["旧词"] } };
    const draft = { ...base, name: "我的名称", constraints: { ...base.constraints, avoidTerms: ["我的词"] } };
    const latest = { ...base, audience: "最新读者", constraints: { ...base.constraints, tone: "专业", avoidTerms: ["他人的词"] } };
    expect(mergeAccountDraft(base, draft, latest)).toEqual({ name: "我的名称", audience: "最新读者",
      constraints: { tone: "专业", avoidTerms: ["我的词"] } });
    expect(accountDraftDifferences(base, draft, latest)).toEqual(expect.arrayContaining([
      { path: "name", latest: "账号", draft: "我的名称", localChanged: true },
      { path: "audience", latest: "最新读者", draft: "读者", localChanged: false },
      { path: "constraints.avoidTerms", latest: ["他人的词"], draft: ["我的词"], localChanged: true },
    ]));
  });
  it("removes a field override and replaces a canvas atomically", () => {
    const base = { image: { imageCount: 3, canvas: { mode: "pixels", widthPx: 1280, heightPx: 720 } } };
    const draft = { image: { canvas: { mode: "ratio", ratioWidth: 16, ratioHeight: 9 } } };
    const latest = { image: { imageCount: 5, canvas: { mode: "pixels", widthPx: 1024, heightPx: 1024 } } };
    expect(mergeAccountDraft<unknown>(base, draft, latest)).toEqual(draft);
  });
});
