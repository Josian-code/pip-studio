type TemplateAssetOrigin = "template" | "system";

type TemplateAssetInsertOptions = {
  inlineBlockTags?: unknown | undefined;
};

type InlineStyleMap = Record<string, string>;

type TemplateSkinVars = Record<string, string>;

function isTemplateAssetElementNode(node: unknown): node is HTMLElement {
  return Boolean(node && typeof node === "object" && "nodeType" in node && node.nodeType === 1);
}

function stripDescendantTemplateAssetAnnotations(root: unknown) {
  if (!isTemplateAssetElementNode(root)) return;
  Array.from(
    root.querySelectorAll?.("[data-ww-source], [data-template-asset-id], [data-template-component-root]") || []
  )
    .filter(isTemplateAssetElementNode)
    .forEach((node) => {
      if (node === root) return;
      node.removeAttribute("data-ww-source");
      node.removeAttribute("data-template-asset-id");
      node.removeAttribute("data-template-component-origin");
      node.removeAttribute("data-template-component-root");
      node.removeAttribute("data-template-component-wrapper");
    });
}

function markTemplateAssetRootNode(node: unknown, componentId = "", componentOrigin: TemplateAssetOrigin = "template") {
  if (!isTemplateAssetElementNode(node)) return;
  stripDescendantTemplateAssetAnnotations(node);
  const safeOrigin = componentOrigin === "system" ? "system" : "template";
  node.setAttribute("data-ww-source", "template-asset");
  node.setAttribute("data-template-component-origin", safeOrigin);
  node.setAttribute("data-template-component-root", "1");
  if (componentId) {
    node.setAttribute("data-template-asset-id", componentId);
  }
}

function stabilizeTemplateAssetInlineStyles(root: unknown, componentOrigin: TemplateAssetOrigin = "template") {
  if (!isTemplateAssetElementNode(root)) return;
  if (componentOrigin === "system") return;
  const headings = [
    ...(String(root.tagName || "").match(/^H[1-6]$/i) ? [root] : []),
    ...Array.from(root.querySelectorAll?.("h1,h2,h3,h4,h5,h6") || []),
  ].filter(isTemplateAssetElementNode);
  headings.forEach((node) => {
    if (!node.style.color) node.style.setProperty("color", "inherit");
    node.style.setProperty("border-left", "0");
    node.style.setProperty("padding-left", "0");
    node.style.setProperty("border-bottom", "0");
  });
  Array.from(root.querySelectorAll?.("p,li,blockquote") || [])
    .filter(isTemplateAssetElementNode)
    .forEach((node) => {
      if (!node.style.color) node.style.setProperty("color", "inherit");
    });
}

function meaningfulTemplateAssetNodes(root: HTMLElement | null) {
  return Array.from(root?.childNodes || []).filter((node) => {
    if (isTemplateAssetElementNode(node)) return true;
    return Boolean(String(node.textContent || "").trim());
  });
}

export function tagTemplateAssetHtml(
  html: unknown,
  componentId = "",
  componentOrigin: TemplateAssetOrigin = "template"
) {
  if (typeof window === "undefined") return String(html || "");
  const safeOrigin = componentOrigin === "system" ? "system" : "template";
  const doc = new window.DOMParser().parseFromString(
    `<div data-asset-root="1">${String(html || "")}</div>`,
    "text/html"
  );
  const root = doc.querySelector("[data-asset-root='1']");
  if (!isTemplateAssetElementNode(root)) return String(html || "");
  const meaningfulNodes = meaningfulTemplateAssetNodes(root);
  if (meaningfulNodes.length === 1 && isTemplateAssetElementNode(meaningfulNodes[0])) {
    markTemplateAssetRootNode(meaningfulNodes[0], componentId, safeOrigin);
    stabilizeTemplateAssetInlineStyles(meaningfulNodes[0], safeOrigin);
    return root.innerHTML.trim();
  }
  if (meaningfulNodes.length > 1) {
    const wrapper = doc.createElement("section");
    markTemplateAssetRootNode(wrapper, componentId, safeOrigin);
    wrapper.setAttribute("data-template-component-wrapper", "1");
    wrapper.setAttribute("style", "display:block;margin:0;padding:0;border:0;background:transparent;");
    Array.from(root.childNodes || []).forEach((node) => wrapper.appendChild(node));
    stabilizeTemplateAssetInlineStyles(wrapper, safeOrigin);
    root.appendChild(wrapper);
    return root.innerHTML.trim();
  }
  return root.innerHTML.trim();
}

function isTemplateAssetSourceElement(node: unknown) {
  if (!(node instanceof HTMLElement)) return false;
  return node.getAttribute("data-ww-source") === "template-asset" || node.hasAttribute("data-template-asset-id");
}

function isHtmlSourceLogicalBlock(node: unknown, inlineBlockTags: string[] = []) {
  if (isTemplateAssetSourceElement(node)) return true;
  const element = node as {
    tagName?: string | undefined;
    querySelector?: ((selector: string) => Element | null) | undefined;
  } | null;
  const tagName = element?.tagName?.toLowerCase?.() || "";
  if (!tagName) return false;
  if (tagName === "hr") return true;
  if (tagName === "ul" || tagName === "ol") {
    return Boolean(element?.querySelector?.(":scope > li"));
  }
  if (tagName === "table") {
    return Boolean(element?.querySelector?.("tr"));
  }
  return ["p", "blockquote", "h1", "h2", "h3", "h4", "h5", "h6", "h7", "pre", ...inlineBlockTags].includes(tagName);
}

function hasMeaningfulHtmlSource(node: unknown) {
  if (!(node instanceof HTMLElement)) return false;
  return Boolean((node.textContent || "").trim() || node.querySelector("img, svg, table, pre, hr"));
}

function countHtmlSourceLogicalBlocks(node: unknown, inlineBlockTags: string[] = []): number {
  if (!(node instanceof HTMLElement)) return 0;
  if (isTemplateAssetSourceElement(node)) {
    return hasMeaningfulHtmlSource(node) ? 1 : 0;
  }
  if (isHtmlSourceLogicalBlock(node, inlineBlockTags)) {
    return hasMeaningfulHtmlSource(node) ? 1 : node.tagName.toLowerCase() === "hr" ? 1 : 0;
  }
  return Array.from(node.children || []).reduce(
    (total, child) => total + countHtmlSourceLogicalBlocks(child, inlineBlockTags),
    0
  );
}

export function insertTemplateHtmlAfterLogicalIndex(
  sourceHtml: unknown,
  targetIndex: unknown,
  insertedHtml: unknown,
  options: TemplateAssetInsertOptions = {}
) {
  const inlineBlockTags = Array.isArray(options.inlineBlockTags) ? options.inlineBlockTags.map(String) : [];
  const wrapper = document.createElement("div");
  wrapper.innerHTML = String(sourceHtml || "");

  const fragment = document.createElement("div");
  fragment.innerHTML = String(insertedHtml || "").trim();
  const nodes = Array.from(fragment.childNodes);
  if (!nodes.length) return String(sourceHtml || "");

  const numericIndex = Number(targetIndex);
  if (!Number.isFinite(numericIndex)) {
    wrapper.append(...nodes);
    return wrapper.innerHTML.trim();
  }

  let cursor = 0;
  let inserted = false;
  Array.from(wrapper.children || []).forEach((child) => {
    if (!(child instanceof HTMLElement) || inserted) return;
    const blockCount = countHtmlSourceLogicalBlocks(child, inlineBlockTags);
    const effectiveCount = blockCount > 0 ? blockCount : hasMeaningfulHtmlSource(child) ? 1 : 0;
    if (!effectiveCount) return;
    const start = cursor;
    const end = cursor + effectiveCount;
    if (numericIndex >= start && numericIndex < end) {
      child.after(...nodes);
      inserted = true;
    }
    cursor = end;
  });

  if (!inserted) {
    wrapper.append(...nodes);
  }
  return wrapper.innerHTML.trim();
}

function parseInlineStyle(styleText: unknown): InlineStyleMap {
  return String(styleText || "")
    .split(";")
    .map((item) => item.trim())
    .filter(Boolean)
    .reduce<InlineStyleMap>((acc, item) => {
      const separatorIndex = item.indexOf(":");
      if (separatorIndex <= 0) return acc;
      const key = item.slice(0, separatorIndex).trim().toLowerCase();
      const value = item.slice(separatorIndex + 1).trim();
      if (key && value) acc[key] = value;
      return acc;
    }, {});
}

function firstStyleValue(styleMap: InlineStyleMap | undefined, keys: string[]) {
  for (const key of keys) {
    const value = styleMap?.[key];
    if (value) return value;
  }
  return "";
}

function isNeutralSurfaceColor(value: unknown) {
  const normalized = String(value || "")
    .trim()
    .toLowerCase();
  return !normalized || /^(white|#fff|#ffffff|rgb\(255,\s*255,\s*255\))$/.test(normalized);
}

function firstStyledElement(
  root: HTMLElement,
  selector: string,
  predicate: (style: InlineStyleMap, node: HTMLElement) => boolean
) {
  return Array.from(root.querySelectorAll?.(selector) || []).find((node) => {
    if (!isTemplateAssetElementNode(node)) return false;
    const style = parseInlineStyle(node.getAttribute("style"));
    return predicate(style, node);
  });
}

export function extractTemplateSkinVars(previewDoc: unknown): TemplateSkinVars {
  if (typeof window === "undefined" || !String(previewDoc || "").trim()) return {};
  const doc = new window.DOMParser().parseFromString(String(previewDoc), "text/html");
  const body = doc.body;
  if (!body) return {};
  const bodyStyle = parseInlineStyle(body.getAttribute("style"));
  let blocks = Array.from(body.children || []).filter(isTemplateAssetElementNode);
  const onlyBlock = blocks[0];
  if (blocks.length === 1 && onlyBlock && ["SECTION", "DIV", "ARTICLE"].includes(onlyBlock.tagName)) {
    const children = Array.from(onlyBlock.children || []).filter(isTemplateAssetElementNode);
    if (children.length >= 2) blocks = children;
  }
  const nonTitleBlocks = blocks.filter((node) => !node.querySelector?.("h1"));
  const styledBlocks = nonTitleBlocks.length ? nonTitleBlocks : blocks;
  const accentBlock =
    styledBlocks.find((node) => {
      const style = parseInlineStyle(node.getAttribute("style"));
      const background = firstStyleValue(style, ["background", "background-color"]);
      return background && !/^#?fff(?:fff)?$/i.test(background) && !/white/i.test(background);
    }) || styledBlocks[0];
  const paperBlock =
    styledBlocks.find((node) => {
      const style = parseInlineStyle(node.getAttribute("style"));
      return /white|#fff|#ffffff/i.test(firstStyleValue(style, ["background", "background-color"]));
    }) || styledBlocks[0];
  const accentStyle = parseInlineStyle(accentBlock?.getAttribute?.("style"));
  const paperStyle = parseInlineStyle(paperBlock?.getAttribute?.("style"));
  const headingNode = firstStyledElement(body, "h2[style], h3[style], h4[style]", (style) =>
    Boolean(firstStyleValue(style, ["color"]))
  );
  const headingStyle = parseInlineStyle(headingNode?.getAttribute?.("style"));
  const highlightNode = firstStyledElement(
    body,
    "blockquote[style], section[style], div[style], p[style]",
    (style, node) => {
      if (node.querySelector?.("h1, h2")) return false;
      const background = firstStyleValue(style, ["background", "background-color"]);
      return Boolean(firstStyleValue(style, ["border-left"]) || (background && !isNeutralSurfaceColor(background)));
    }
  );
  const highlightStyle = parseInlineStyle(highlightNode?.getAttribute?.("style"));
  const vars: TemplateSkinVars = {};
  const bodyBackground = firstStyleValue(bodyStyle, ["background", "background-color"]);
  const bodyColor = firstStyleValue(bodyStyle, ["color"]);
  const fontFamily = firstStyleValue(bodyStyle, ["font-family"]);
  const accentBackground = firstStyleValue(accentStyle, ["background", "background-color"]);
  const accentColor = firstStyleValue(accentStyle, ["color"]);
  const paperBackground = firstStyleValue(paperStyle, ["background", "background-color"]);
  const paperShadow = firstStyleValue(paperStyle, ["box-shadow"]);
  const paperRadius = firstStyleValue(paperStyle, ["border-radius"]);
  const headingColor = firstStyleValue(headingStyle, ["color"]);
  const highlightBackground = firstStyleValue(highlightStyle, ["background", "background-color"]);
  const highlightBorder = firstStyleValue(highlightStyle, ["border-left", "border-left-color"]);
  const highlightColor = firstStyleValue(highlightStyle, ["color"]);
  if (bodyBackground) vars["--template-body-bg"] = bodyBackground;
  if (bodyColor) vars["--template-body-color"] = bodyColor;
  if (fontFamily) vars["--template-font-family"] = fontFamily;
  if (accentBackground) vars["--template-accent-bg"] = accentBackground;
  if (accentColor) vars["--template-accent-color"] = accentColor;
  if (paperBackground) vars["--template-paper-bg"] = paperBackground;
  if (paperShadow) vars["--template-paper-shadow"] = paperShadow;
  if (paperRadius) vars["--template-paper-radius"] = paperRadius;
  if (headingColor) vars["--template-heading-color"] = headingColor;
  if (highlightBackground) vars["--template-highlight-bg"] = highlightBackground;
  if (highlightBorder) vars["--template-highlight-border"] = highlightBorder;
  if (highlightColor) vars["--template-highlight-color"] = highlightColor;
  return vars;
}
