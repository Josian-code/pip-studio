import { beforeEach, describe, expect, it } from "vitest";

import { useNewArticlePreviewBridgeState } from "./useNewArticlePreviewBridgeState";

describe("useNewArticlePreviewBridgeState", () => {
  beforeEach(() => {
    document.body.innerHTML = "";
  });

  it("keeps iframe preview elements as the active inline edit node", () => {
    const iframe = document.createElement("iframe");
    document.body.appendChild(iframe);
    const paragraph = iframe.contentDocument!.createElement("p");

    const bridge = useNewArticlePreviewBridgeState();
    bridge.inlineEditingState.node = paragraph;

    expect(bridge.inlineEditNode).toBe(paragraph);
  });
});
