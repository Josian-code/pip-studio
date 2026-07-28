import { describe, expect, it } from "vitest";

import { toEditorSavePayload } from "./editor.api";

describe("editor.api", () => {
  it("builds lowerCamel editor save payload with stable defaults", () => {
    expect(
      toEditorSavePayload({
        contentFormat: "html",
        htmlContent: "<p>正文</p>",
        templateKey: "custom-key",
        title: "标题",
      })
    ).toEqual({
      contentFormat: "html",
      htmlContent: "<p>正文</p>",
      markdownContent: "",
      summary: "",
      templateKey: "custom-key",
      templateKind: "system_theme",
      templateLabel: "",
      templateScope: "system",
      themeName: "professional-clean",
      title: "标题",
    });
  });
});
