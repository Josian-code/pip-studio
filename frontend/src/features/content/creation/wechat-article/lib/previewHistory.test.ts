import { describe, expect, it } from "vitest";

import { createPreviewHistory } from "./previewHistory";

describe("previewHistory", () => {
  it("normalizes cloned snapshots with existing fallback semantics", () => {
    const history = createPreviewHistory();

    expect(history.cloneSnapshot()).toEqual({ articleTitle: "", markdown: "" });
    expect(history.cloneSnapshot({ articleTitle: 0, markdown: false })).toEqual({
      articleTitle: "",
      markdown: "",
    });
    expect(history.cloneSnapshot({ articleTitle: 123, markdown: "<p>正文</p>" })).toEqual({
      articleTitle: "123",
      markdown: "<p>正文</p>",
    });
  });

  it("deduplicates adjacent undo snapshots and respects max entries", () => {
    const history = createPreviewHistory({ maxEntries: 2 });

    history.pushUndo({ articleTitle: "A", markdown: "one" });
    history.pushUndo({ articleTitle: "A", markdown: "one" });
    history.pushUndo({ articleTitle: "B", markdown: "two" });
    history.pushUndo({ articleTitle: "C", markdown: "three" });

    expect(history.popUndo()).toEqual({ articleTitle: "C", markdown: "three" });
    expect(history.popUndo()).toEqual({ articleTitle: "B", markdown: "two" });
    expect(history.popUndo()).toBeNull();
  });

  it("keeps redo state unless a new baseline is remembered", () => {
    const history = createPreviewHistory();

    history.pushRedo({ articleTitle: "redo", markdown: "redo html" });
    history.setTransientRedoHtml("<p>redo</p>");

    history.pushUndo({ articleTitle: "undo", markdown: "undo html" });
    expect(history.hasRedo).toBe(true);
    expect(history.canRedo).toBe(true);
    expect(history.transientRedoHtml).toBe("<p>redo</p>");

    history.rememberBaseline({ articleTitle: "base", markdown: "base html" });
    expect(history.hasRedo).toBe(false);
    expect(history.canRedo).toBe(false);
    expect(history.transientRedoHtml).toBe("");
    expect(history.popRedo()).toBeNull();
  });

  it("resets stacks and transient redo html", () => {
    const history = createPreviewHistory();

    history.pushUndo({ articleTitle: "undo", markdown: "undo html" });
    history.pushRedo({ articleTitle: "redo", markdown: "redo html" });
    history.setTransientRedoHtml(0);

    expect(history.transientRedoHtml).toBe("");
    expect(history.hasUndo).toBe(true);
    expect(history.hasRedo).toBe(true);

    history.setTransientRedoHtml("<p>redo</p>");
    history.reset();

    expect(history.hasUndo).toBe(false);
    expect(history.hasRedo).toBe(false);
    expect(history.canRedo).toBe(false);
    expect(history.popUndo()).toBeNull();
    expect(history.popRedo()).toBeNull();
  });
});
