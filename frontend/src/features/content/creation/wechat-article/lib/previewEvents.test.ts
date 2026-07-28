import { describe, expect, it } from "vitest";

import {
  isNativeTextFieldTarget,
  normalizedShortcutKey,
  shortcutTargetElement,
  shouldKeepPreviewSelectionForOutsideEvent,
  usesPrimaryShortcutModifier,
} from "./previewEvents";

describe("previewEvents", () => {
  it("normalizes shortcut targets from elements and child text nodes", () => {
    const button = document.createElement("button");
    const label = document.createTextNode("保存");
    button.appendChild(label);

    expect(shortcutTargetElement(button)).toBe(button);
    expect(shortcutTargetElement(label)).toBe(button);
    expect(shortcutTargetElement(null)).toBeNull();
  });

  it("normalizes shortcut keys and primary modifiers with existing fallback semantics", () => {
    expect(normalizedShortcutKey({ key: "Z" })).toBe("z");
    expect(normalizedShortcutKey({ key: 0 })).toBe("");
    expect(normalizedShortcutKey(null)).toBe("");

    expect(usesPrimaryShortcutModifier({ metaKey: true })).toBe(true);
    expect(usesPrimaryShortcutModifier({ ctrlKey: true, altKey: false })).toBe(true);
    expect(usesPrimaryShortcutModifier({ ctrlKey: true, altKey: true })).toBe(false);
    expect(usesPrimaryShortcutModifier({})).toBe(false);
  });

  it("keeps preview selection for prevented events and matching outside selectors", () => {
    const root = document.createElement("section");
    root.innerHTML = '<button class="toolbar-action"><span>按钮</span></button><p>正文</p>';
    const toolbarButton = root.querySelector(".toolbar-action");
    const paragraph = root.querySelector("p");

    expect(shouldKeepPreviewSelectionForOutsideEvent({ defaultPrevented: true, target: paragraph }, [])).toBe(true);
    expect(
      shouldKeepPreviewSelectionForOutsideEvent({ target: document.createTextNode("text") }, [".toolbar-action"])
    ).toBe(true);
    expect(shouldKeepPreviewSelectionForOutsideEvent({ target: toolbarButton }, [".toolbar-action"])).toBe(true);
    expect(shouldKeepPreviewSelectionForOutsideEvent({ target: paragraph }, [".toolbar-action"])).toBe(false);
    expect(shouldKeepPreviewSelectionForOutsideEvent({ target: paragraph })).toBe(false);
  });

  it("clears preview selection for blank areas inside kept containers", () => {
    const root = document.createElement("section");
    root.innerHTML = `
      <aside class="template-asset-sidebar">
        <div class="sidebar-blank"></div>
        <button class="insert-action">插入</button>
      </aside>
    `;
    const blank = root.querySelector(".sidebar-blank");
    const button = root.querySelector(".insert-action");

    expect(shouldKeepPreviewSelectionForOutsideEvent({ target: blank }, [".template-asset-sidebar"])).toBe(false);
    expect(shouldKeepPreviewSelectionForOutsideEvent({ target: button }, [".template-asset-sidebar"])).toBe(true);
  });

  it("keeps preview selection for the whole rich editor toolbar surface", () => {
    const root = document.createElement("section");
    root.innerHTML = `
      <div class="rte-toolbar-stack">
        <div class="toolbar-gap"></div>
        <select class="rte-toolbar-select"></select>
      </div>
      <div class="rte-toolbar-panel"><span class="panel-gap"></span></div>
    `;
    const toolbarGap = root.querySelector(".toolbar-gap");
    const select = root.querySelector("select");
    const panelGap = root.querySelector(".panel-gap");

    expect(shouldKeepPreviewSelectionForOutsideEvent({ target: toolbarGap }, [".rte-toolbar-stack"])).toBe(true);
    expect(shouldKeepPreviewSelectionForOutsideEvent({ target: select }, [".rte-toolbar-stack"])).toBe(true);
    expect(shouldKeepPreviewSelectionForOutsideEvent({ target: panelGap }, [".rte-toolbar-panel"])).toBe(true);
  });

  it("detects native text field targets and preview-source exclusions", () => {
    const textarea = document.createElement("textarea");
    const select = document.createElement("select");
    const input = document.createElement("input");
    const buttonInput = document.createElement("input");
    buttonInput.setAttribute("type", "button");
    const previewSourceInput = document.createElement("input");
    previewSourceInput.setAttribute("data-preview-source-index", "0");

    expect(isNativeTextFieldTarget(textarea)).toBe(true);
    expect(isNativeTextFieldTarget(select)).toBe(true);
    expect(isNativeTextFieldTarget(input)).toBe(true);
    expect(isNativeTextFieldTarget(buttonInput)).toBe(false);
    expect(isNativeTextFieldTarget(previewSourceInput)).toBe(false);
  });

  it("treats active inline edit descendants as native editing targets", () => {
    const inlineEditNode = document.createElement("div");
    Object.defineProperty(inlineEditNode, "isContentEditable", {
      configurable: true,
      value: true,
    });
    const child = document.createElement("span");
    inlineEditNode.appendChild(child);
    const plainEditable = document.createElement("p");
    Object.defineProperty(plainEditable, "isContentEditable", {
      configurable: true,
      value: true,
    });

    expect(isNativeTextFieldTarget(child, { inlineEditNode })).toBe(true);
    expect(isNativeTextFieldTarget(plainEditable)).toBe(true);
    expect(isNativeTextFieldTarget(document.createElement("button"))).toBe(false);
  });
});
