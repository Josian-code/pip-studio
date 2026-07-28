type TemplateAssetElement = Element & {
  style: CSSStyleDeclaration;
};

function isTemplateAssetElementNode(node: unknown): node is TemplateAssetElement {
  return Boolean(node && (node as { nodeType?: unknown }).nodeType === 1);
}

function markTemplateAssetRootNode(
  node: unknown,
  componentId: unknown = "",
  componentOrigin: unknown = "template"
): void {
  if (!isTemplateAssetElementNode(node)) return;
  stripDescendantTemplateAssetAnnotations(node);
  const safeOrigin = componentOrigin === "system" ? "system" : "template";
  node.setAttribute("data-ww-source", "template-asset");
  node.setAttribute("data-template-component-origin", safeOrigin);
  node.setAttribute("data-template-component-root", "1");
  if (componentId) {
    node.setAttribute("data-template-asset-id", String(componentId));
  }
}

function stripDescendantTemplateAssetAnnotations(root: unknown): void {
  if (!isTemplateAssetElementNode(root)) return;
  Array.from(
    root.querySelectorAll?.("[data-ww-source], [data-template-asset-id], [data-template-component-root]") || []
  ).forEach((node) => {
    if (node === root) return;
    node.removeAttribute("data-ww-source");
    node.removeAttribute("data-template-asset-id");
    node.removeAttribute("data-template-component-origin");
    node.removeAttribute("data-template-component-root");
    node.removeAttribute("data-template-component-wrapper");
  });
}

function stabilizeTemplateAssetInlineStyles(root: unknown, componentOrigin: unknown = "template"): void {
  if (!isTemplateAssetElementNode(root)) return;
  if (componentOrigin === "system") return;
  const scoped = [
    ...(String(root.tagName || "").match(/^H[1-6]$/i) ? [root] : []),
    ...Array.from(root.querySelectorAll?.("h1,h2,h3,h4,h5,h6") || []),
  ] as TemplateAssetElement[];
  scoped.forEach((node) => {
    if (!node.style.color) {
      node.style.setProperty("color", "inherit");
    }
    node.style.setProperty("border-left", "0");
    node.style.setProperty("padding-left", "0");
    node.style.setProperty("border-bottom", "0");
  });

  Array.from(root.querySelectorAll?.("p,li,blockquote") || []).forEach((node) => {
    const element = node as TemplateAssetElement;
    if (!element.style.color) {
      element.style.setProperty("color", "inherit");
    }
  });
}

function meaningfulTemplateAssetNodes(root: Element | null | undefined): ChildNode[] {
  return Array.from(root?.childNodes || []).filter((node) => {
    if (isTemplateAssetElementNode(node)) return true;
    return Boolean(String(node.textContent || "").trim());
  });
}

function parseTemplateAssetRoot(html: unknown): { doc: Document; root: Element } | null {
  const Parser = globalThis.DOMParser;
  if (!Parser) return null;
  const doc = new Parser().parseFromString(`<div data-asset-root="1">${String(html || "")}</div>`, "text/html");
  const root = doc.querySelector("[data-asset-root='1']");
  return root ? { doc, root } : null;
}

export function tagTemplateAssetSourceHtml(
  html: unknown,
  componentId: unknown = "",
  componentOrigin: unknown = "template"
): string {
  const parsed = parseTemplateAssetRoot(html);
  if (!parsed) return String(html || "");
  const { doc, root } = parsed;
  const meaningfulNodes = meaningfulTemplateAssetNodes(root);
  if (meaningfulNodes.length === 1 && isTemplateAssetElementNode(meaningfulNodes[0])) {
    markTemplateAssetRootNode(meaningfulNodes[0], componentId, componentOrigin);
    stabilizeTemplateAssetInlineStyles(meaningfulNodes[0], componentOrigin);
    return root.innerHTML.trim();
  }
  if (meaningfulNodes.length > 1) {
    const wrapper = doc.createElement("section");
    markTemplateAssetRootNode(wrapper, componentId, componentOrigin);
    wrapper.setAttribute("data-template-component-wrapper", "1");
    wrapper.setAttribute("style", "display:block;margin:0;padding:0;border:0;background:transparent;");
    Array.from(root.childNodes || []).forEach((node) => wrapper.appendChild(node));
    stabilizeTemplateAssetInlineStyles(wrapper, componentOrigin);
    root.appendChild(wrapper);
    return root.innerHTML.trim();
  }
  return root.innerHTML.trim();
}
