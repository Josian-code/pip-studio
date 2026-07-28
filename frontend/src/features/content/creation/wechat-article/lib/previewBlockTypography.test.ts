import { afterEach, describe, expect, it } from "vitest";

import { BASE_PREVIEW_QUOTE_ACCENT } from "../config";
import {
  applyPreviewBlockTypography,
  normalizePreviewDocumentHeadingTypography,
  normalizePreviewHeadingTypography,
  previewSourceBlockHtml,
} from "./previewBlockTypography";

function expectHeadingBaseStyle(
  node: HTMLElement,
  fontSize: string,
  lineHeight: string,
  fontWeight: string,
  margin: string
) {
  expect(node.style.fontSize).toBe(fontSize);
  expect(node.style.lineHeight).toBe(lineHeight);
  expect(node.style.fontWeight).toBe(fontWeight);
  expect(node.style.margin).toBe(margin);
  expect(node.style.letterSpacing).toBe("0px");
  expect(node.style.display).toBe("block");
}

describe("previewBlockTypography", () => {
  afterEach(() => {
    document.body.innerHTML = "";
  });

  it("applies heading typography and keeps inline accent color priority", () => {
    const heading = document.createElement("h2");
    const originalGetAttribute = heading.getAttribute.bind(heading);
    heading.getAttribute = (name: string) =>
      name === "style" ? "border-bottom: 2px solid #112233;" : originalGetAttribute(name);

    applyPreviewBlockTypography(heading, "h2", {
      fallbackAccent: "#445566",
      primaryColor: "#abcdef",
      quoteAccent: "#778899",
    });

    expectHeadingBaseStyle(heading, "30px", "1.28", "800", "30px 0px 18px");
    expect(heading.style.paddingLeft).toBe("14px");
    expect(heading.style.borderLeftWidth).toBe("4px");
    expect(heading.style.borderLeftStyle).toBe("solid");
    expect(heading.style.borderLeftColor).toBe("rgb(17, 34, 51)");
    expect(heading.style.paddingBottom).toBe("0px");
    expect(heading.style.borderBottom).toBe("0px");
    expect(heading.style.backgroundImage).toBe("none");
    expect(heading.style.backgroundSize).toBe("auto");
    expect(heading.style.backgroundPosition).toBe("initial");
    expect(heading.style.backgroundRepeat).toBe("initial");
  });

  it("uses primary, quote, fallback and default accent in the existing order", () => {
    const primaryHeading = document.createElement("h3");
    const quoteHeading = document.createElement("h3");
    const fallbackHeading = document.createElement("h3");
    const defaultHeading = document.createElement("h3");

    applyPreviewBlockTypography(primaryHeading, "h3", {
      primaryColor: "#abcdef",
      quoteAccent: "#112233",
      fallbackAccent: "#445566",
    });
    applyPreviewBlockTypography(quoteHeading, "h3", {
      quoteAccent: "#112233",
      fallbackAccent: "#445566",
    });
    applyPreviewBlockTypography(fallbackHeading, "h3", {
      fallbackAccent: "#445566",
    });
    applyPreviewBlockTypography(defaultHeading, "h3");

    expect(primaryHeading.style.borderLeftColor).toBe("rgb(171, 205, 239)");
    expect(quoteHeading.style.borderLeftColor).toBe("rgb(17, 34, 51)");
    expect(fallbackHeading.style.borderLeftColor).toBe("rgb(68, 85, 102)");
    expect(defaultHeading.style.borderLeftColor).toBe("rgb(94, 92, 230)");
    expect(BASE_PREVIEW_QUOTE_ACCENT).toBe("#5e5ce6");
  });

  it("applies h1 base typography without heading accent chrome", () => {
    const heading = document.createElement("h1");

    applyPreviewBlockTypography(heading, "h1", {
      primaryColor: "#abcdef",
    });

    expectHeadingBaseStyle(heading, "34px", "1.24", "800", "34px 0px 20px");
    expect(heading.style.borderLeft).toBe("");
    expect(heading.style.paddingLeft).toBe("");
  });

  it("applies paragraph typography and clears heading chrome", () => {
    const paragraph = document.createElement("p");
    paragraph.style.paddingLeft = "20px";
    paragraph.style.borderLeft = "4px solid #123456";
    paragraph.style.paddingBottom = "8px";
    paragraph.style.borderBottom = "2px solid #654321";
    paragraph.style.backgroundImage = "linear-gradient(red, blue)";
    paragraph.style.backgroundSize = "cover";
    paragraph.style.backgroundPosition = "center";
    paragraph.style.backgroundRepeat = "repeat";

    applyPreviewBlockTypography(paragraph, "p");

    expectHeadingBaseStyle(paragraph, "16px", "1.9", "400", "0px 0px 18px");
    expect(paragraph.style.paddingLeft).toBe("");
    expect(paragraph.style.borderLeft).toBe("");
    expect(paragraph.style.paddingBottom).toBe("");
    expect(paragraph.style.borderBottom).toBe("");
    expect(paragraph.style.backgroundImage).toBe("none");
    expect(paragraph.style.backgroundSize).toBe("auto");
    expect(paragraph.style.backgroundPosition).toBe("initial");
    expect(paragraph.style.backgroundRepeat).toBe("initial");
  });

  it("skips template asset nodes and unsupported tags", () => {
    const templateRoot = document.createElement("section");
    templateRoot.setAttribute("data-template-asset-id", "asset-1");
    const heading = document.createElement("h2");
    templateRoot.appendChild(heading);
    document.body.appendChild(templateRoot);
    const div = document.createElement("div");

    applyPreviewBlockTypography(heading, "h2", { primaryColor: "#abcdef" });
    applyPreviewBlockTypography(div, "div", { primaryColor: "#abcdef" });

    expect(heading.getAttribute("style")).toBeNull();
    expect(div.getAttribute("style")).toBeNull();
  });

  it("normalizes only h2-h4 descendants inside a root", () => {
    const root = document.createElement("section");
    root.innerHTML = "<h1>一级</h1><h2>二级</h2><h3>三级</h3><h4>四级</h4><h5>五级</h5>";

    normalizePreviewHeadingTypography(root, {
      primaryColor: "#abcdef",
    });

    expect((root.querySelector("h1") as HTMLElement).getAttribute("style")).toBeNull();
    expect((root.querySelector("h2") as HTMLElement).style.fontSize).toBe("30px");
    expect((root.querySelector("h3") as HTMLElement).style.fontSize).toBe("26px");
    expect((root.querySelector("h4") as HTMLElement).style.fontSize).toBe("22px");
    expect((root.querySelector("h5") as HTMLElement).getAttribute("style")).toBeNull();
    expect(normalizePreviewHeadingTypography(null)).toBeUndefined();
  });

  it("normalizes document heading typography while preserving doctype", () => {
    const html = "<!doctype html><html><head><title>T</title></head><body><h2>标题</h2><p>正文</p></body></html>";

    const normalized = normalizePreviewDocumentHeadingTypography(html, {
      primaryColor: "#abcdef",
    });

    expect(normalized.startsWith("<!doctype html>\n")).toBe(true);
    expect(normalized).toContain(
      '<h2 style="font-size: 30px; line-height: 1.28; font-weight: 800; margin: 30px 0px 18px;'
    );
    expect(normalizePreviewDocumentHeadingTypography("   ")).toBe("");
  });

  it("returns raw document html when DOMParser is unavailable", () => {
    const originalParser = globalThis.DOMParser;

    try {
      Reflect.deleteProperty(globalThis, "DOMParser");

      expect(normalizePreviewDocumentHeadingTypography("<html><body><h2>标题</h2></body></html>")).toBe(
        "<html><body><h2>标题</h2></body></html>"
      );
    } finally {
      globalThis.DOMParser = originalParser;
    }
  });

  it("builds source block html with existing p fallback and custom heading tags", () => {
    const paragraph = previewSourceBlockHtml("p", "");
    const h7 = previewSourceBlockHtml("h7", " 小标题 ", {
      headingTags: ["h7"],
      primaryColor: "#abcdef",
    });

    expect(paragraph).toBe(
      '<p style="font-size: 16px; line-height: 1.9; font-weight: 400; margin: 0px 0px 18px; letter-spacing: 0px; display: block; background-image: none; background-size: auto; background-position: initial; background-repeat: initial;"><br></p>'
    );
    expect(h7).toContain("font-size: 17px");
    expect(h7).toContain("border-left: 2px solid rgb(171, 205, 239)");
    expect(h7).toContain(">小标题</h7>");
  });
});
