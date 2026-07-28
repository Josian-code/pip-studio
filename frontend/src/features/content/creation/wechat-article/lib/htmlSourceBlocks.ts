const DEFAULT_HEADING_TAGS = ["h1", "h2", "h3", "h4", "h5", "h6", "h7"];

type HtmlSourceBlockOptions = {
  headingTags?: string[] | undefined;
};

type HtmlSourceModuleEntry = {
  count: number;
  end: number;
  node: Element;
  start: number;
};

type HtmlSourceMoveResult = {
  html: string;
  moved: boolean;
  newIndex: number;
};

function isDomElement(node: unknown): node is Element {
  return Boolean(node && typeof node === "object" && (node as { nodeType?: unknown }).nodeType === 1);
}

function isTemplateAssetSourceElement(node: unknown): boolean {
  if (!isDomElement(node)) return false;
  return node.getAttribute("data-ww-source") === "template-asset" || node.hasAttribute("data-template-asset-id");
}

export function isHtmlSourceLogicalBlock(node: unknown, options: HtmlSourceBlockOptions = {}): boolean {
  if (isTemplateAssetSourceElement(node)) return true;
  const element = isDomElement(node) ? node : null;
  const tagName = element?.tagName?.toLowerCase?.() || "";
  if (!tagName) return false;
  if (tagName === "hr") return true;
  if (tagName === "ul" || tagName === "ol") return Boolean(element?.querySelector(":scope > li"));
  if (tagName === "table") return Boolean(element?.querySelector("tr"));
  const headingTags = options.headingTags || DEFAULT_HEADING_TAGS;
  return ["p", "blockquote", ...headingTags, "pre"].includes(tagName);
}

export function hasMeaningfulHtmlSource(node: unknown): boolean {
  if (!(node instanceof HTMLElement)) return false;
  return Boolean((node.textContent || "").trim() || node.querySelector("img, svg, table, pre, hr"));
}

export function countHtmlSourceLogicalBlocks(node: unknown, options: HtmlSourceBlockOptions = {}): number {
  if (!(node instanceof HTMLElement)) return 0;
  if (isTemplateAssetSourceElement(node)) {
    return hasMeaningfulHtmlSource(node) ? 1 : 0;
  }
  if (isHtmlSourceLogicalBlock(node, options)) {
    return hasMeaningfulHtmlSource(node) ? 1 : node.tagName.toLowerCase() === "hr" ? 1 : 0;
  }
  return Array.from(node.children || []).reduce<number>(
    (total, child) => total + countHtmlSourceLogicalBlocks(child, options),
    0
  );
}

export function collectHtmlSourceLogicalBlocks(root: unknown, options: HtmlSourceBlockOptions = {}): HTMLElement[] {
  const blocks: HTMLElement[] = [];
  const walk = (node: unknown): void => {
    if (!(node instanceof HTMLElement)) return;
    if (node.hasAttribute("data-template-cover-hidden")) return;
    if (isHtmlSourceLogicalBlock(node, options)) {
      blocks.push(node);
      return;
    }
    Array.from(node.children || []).forEach((child) => walk(child));
  };
  const children = root && typeof root === "object" ? (root as { children?: ArrayLike<unknown> }).children : null;
  Array.from(children || []).forEach((child) => walk(child));
  return blocks;
}

export function replaceHtmlSourceBlockAtIndex(
  sourceHtml: unknown,
  targetIndex: unknown,
  replacementHtml: unknown
): string {
  const wrapper = document.createElement("div");
  wrapper.innerHTML = String(sourceHtml || "");
  const numericIndex = Number(targetIndex);
  if (!Number.isFinite(numericIndex)) return String(sourceHtml || "");
  const target = collectHtmlSourceLogicalBlocks(wrapper)[numericIndex] || null;
  if (!(target instanceof HTMLElement)) return String(sourceHtml || "");
  const fragment = document.createElement("div");
  fragment.innerHTML = String(replacementHtml || "").trim();
  const nodes = Array.from(fragment.childNodes);
  if (!nodes.length) {
    target.remove();
  } else {
    target.replaceWith(...nodes);
  }
  return wrapper.innerHTML.trim();
}

export function htmlSourceModuleEntries(
  wrapper: unknown,
  options: HtmlSourceBlockOptions = {}
): HtmlSourceModuleEntry[] {
  const entries: HtmlSourceModuleEntry[] = [];
  let cursor = 0;
  const children =
    wrapper && typeof wrapper === "object" ? (wrapper as { children?: ArrayLike<unknown> }).children : null;
  Array.from(children || []).forEach((child) => {
    if (!isDomElement(child)) return;
    const blockCount = countHtmlSourceLogicalBlocks(child, options);
    const effectiveCount = blockCount > 0 ? blockCount : hasMeaningfulHtmlSource(child) ? 1 : 0;
    if (!effectiveCount) return;
    const start = cursor;
    const end = cursor + effectiveCount;
    entries.push({
      node: child,
      start,
      end,
      count: effectiveCount,
    });
    cursor = end;
  });
  return entries;
}

export function findHtmlSourceModuleEntry(
  wrapper: unknown,
  targetIndex: unknown,
  options: HtmlSourceBlockOptions = {}
): HtmlSourceModuleEntry | null {
  const numericIndex = Number(targetIndex);
  if (!Number.isFinite(numericIndex)) return null;
  const entries = htmlSourceModuleEntries(wrapper, options);
  return entries.find((entry) => numericIndex >= entry.start && numericIndex < entry.end) || null;
}

export function replaceHtmlSourceModuleAtBlockIndex(
  sourceHtml: unknown,
  targetIndex: unknown,
  replacementHtml: unknown,
  options: HtmlSourceBlockOptions = {}
): string {
  const wrapper = document.createElement("div");
  wrapper.innerHTML = String(sourceHtml || "");
  const entry = findHtmlSourceModuleEntry(wrapper, targetIndex, options);
  if (!entry?.node) return String(sourceHtml || "");
  const fragment = document.createElement("div");
  fragment.innerHTML = String(replacementHtml || "").trim();
  const nodes = Array.from(fragment.childNodes);
  if (!nodes.length) {
    entry.node.remove();
  } else {
    entry.node.replaceWith(...nodes);
  }
  return wrapper.innerHTML.trim();
}

export function hasMeaningfulEditorContent(content: unknown = "", format: unknown = "markdown"): boolean {
  const raw = String(content || "");
  if (!raw.trim()) return false;
  if (format !== "html") {
    return Boolean(raw.replace(/[#>*_`\-\s]/g, "").trim());
  }
  const wrapper = document.createElement("div");
  wrapper.innerHTML = raw;
  wrapper.querySelectorAll("script, style, template").forEach((node) => node.remove());
  return Boolean(
    (wrapper.textContent || "").replace(/\u200b/g, "").trim() ||
    wrapper.querySelector("img, svg, table, pre, hr, video, canvas")
  );
}

export function insertHtmlSourceBlockRelative(
  sourceHtml: unknown,
  targetIndex: unknown,
  insertedHtml: unknown,
  placement = "after"
): string {
  const wrapper = document.createElement("div");
  wrapper.innerHTML = String(sourceHtml || "");
  const fragment = document.createElement("div");
  fragment.innerHTML = String(insertedHtml || "").trim();
  const nodes = Array.from(fragment.childNodes);
  if (!nodes.length) return String(sourceHtml || "");

  const numericIndex = Number(targetIndex);
  if (!Number.isFinite(numericIndex)) {
    if (placement === "before" && wrapper.firstChild) {
      wrapper.prepend(...nodes);
    } else {
      wrapper.append(...nodes);
    }
    return wrapper.innerHTML.trim();
  }

  const blocks = collectHtmlSourceLogicalBlocks(wrapper);
  const target = blocks[numericIndex] || null;
  if (!(target instanceof HTMLElement)) {
    wrapper.append(...nodes);
    return wrapper.innerHTML.trim();
  }

  if (placement === "before") {
    target.before(...nodes);
  } else {
    target.after(...nodes);
  }
  return wrapper.innerHTML.trim();
}

export function insertHtmlSourceBlockAfterIndex(
  sourceHtml: unknown,
  targetIndex: unknown,
  insertedHtml: unknown
): string {
  return insertHtmlSourceBlockRelative(sourceHtml, targetIndex, insertedHtml, "after");
}

export function insertHtmlSourceModuleRelativeAtBlockIndex(
  sourceHtml: unknown,
  targetIndex: unknown,
  insertedHtml: unknown,
  placement = "after"
): string {
  const wrapper = document.createElement("div");
  wrapper.innerHTML = String(sourceHtml || "");
  const fragment = document.createElement("div");
  fragment.innerHTML = String(insertedHtml || "").trim();
  const nodes = Array.from(fragment.childNodes);
  if (!nodes.length) return String(sourceHtml || "");

  const numericIndex = Number(targetIndex);
  if (!Number.isFinite(numericIndex)) {
    if (placement === "before" && wrapper.firstChild) {
      wrapper.prepend(...nodes);
    } else {
      wrapper.append(...nodes);
    }
    return wrapper.innerHTML.trim();
  }

  const entry = findHtmlSourceModuleEntry(wrapper, numericIndex);
  if (!entry?.node) {
    wrapper.append(...nodes);
    return wrapper.innerHTML.trim();
  }

  if (placement === "before") {
    entry.node.before(...nodes);
  } else {
    entry.node.after(...nodes);
  }
  return wrapper.innerHTML.trim();
}

export function moveHtmlSourceBlockRelative(
  sourceHtml: unknown,
  sourceIndex: unknown,
  targetIndex: unknown,
  placement = "after"
): HtmlSourceMoveResult {
  const wrapper = document.createElement("div");
  wrapper.innerHTML = String(sourceHtml || "");
  const originalHtml = wrapper.innerHTML.trim();
  const numericSourceIndex = Number(sourceIndex);
  const numericTargetIndex = Number(targetIndex);
  if (!Number.isFinite(numericSourceIndex) || !Number.isFinite(numericTargetIndex)) {
    return { html: originalHtml, moved: false, newIndex: numericSourceIndex };
  }
  const blocks = collectHtmlSourceLogicalBlocks(wrapper);
  const source = blocks[numericSourceIndex] || null;
  const target = blocks[numericTargetIndex] || null;
  if (
    !isDomElement(source) ||
    !isDomElement(target) ||
    source === target ||
    source.contains(target) ||
    target.contains(source)
  ) {
    return { html: originalHtml, moved: false, newIndex: numericSourceIndex };
  }

  if (String(placement || "").toLowerCase() === "before") {
    target.before(source);
  } else {
    target.after(source);
  }
  const nextHtml = wrapper.innerHTML.trim();
  const nextBlocks = collectHtmlSourceLogicalBlocks(wrapper);
  const newIndex = nextBlocks.findIndex((node) => node === source);
  return {
    html: nextHtml,
    moved: Boolean(nextHtml && nextHtml !== originalHtml),
    newIndex: newIndex >= 0 ? newIndex : numericTargetIndex,
  };
}
