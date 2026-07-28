type DisablePreviewInlineEditingOptions = {
  restore?: unknown | undefined;
  originalHtml?: unknown | undefined;
  normalize?: ((node: Element) => void) | undefined;
};

type PreviewInlineEditingHandlers = {
  onBlur?: EventListener | undefined;
  onInput?: EventListener | undefined;
  onKeydown?: EventListener | undefined;
  onSelectionSync?: EventListener | undefined;
  onSelectionChange?: EventListener | undefined;
};

function isDomElement(node: unknown): node is Element {
  return Boolean(node && typeof node === "object" && (node as { nodeType?: unknown }).nodeType === 1);
}

export function clearPreviewInlineEditingState(root: unknown, exceptNode: unknown = null): void {
  if (!isDomElement(root)) return;
  root.querySelectorAll(".is-preview-inline-editing").forEach((item) => {
    if (item === exceptNode) return;
    item.removeAttribute("contenteditable");
    item.removeAttribute("spellcheck");
    item.classList.remove("is-preview-inline-editing");
  });
}

export function enablePreviewInlineEditing(node: unknown): void {
  if (!isDomElement(node)) return;
  clearPreviewInlineEditingState(node.ownerDocument?.body, node);
  node.setAttribute("contenteditable", "true");
  node.setAttribute("spellcheck", "false");
  node.classList.add("is-preview-inline-editing");
}

export function disablePreviewInlineEditing(node: unknown, options: DisablePreviewInlineEditingOptions = {}): void {
  if (!isDomElement(node)) return;
  if (options.restore) {
    node.innerHTML = String(options.originalHtml || "");
  } else {
    options.normalize?.(node);
  }
  node.removeAttribute("contenteditable");
  node.removeAttribute("spellcheck");
  node.classList.remove("is-preview-inline-editing");
}

export function bindPreviewInlineEditingEvents(
  target: unknown,
  handlers: PreviewInlineEditingHandlers = {}
): (() => void) | null {
  if (!isDomElement(target)) return null;
  const doc = target.ownerDocument;
  if (handlers.onBlur) target.addEventListener("blur", handlers.onBlur);
  if (handlers.onInput) target.addEventListener("input", handlers.onInput);
  if (handlers.onKeydown) target.addEventListener("keydown", handlers.onKeydown);
  if (handlers.onSelectionSync) {
    target.addEventListener("mouseup", handlers.onSelectionSync);
    target.addEventListener("keyup", handlers.onSelectionSync);
    target.addEventListener("click", handlers.onSelectionSync);
  }
  if (handlers.onSelectionChange) {
    doc?.addEventListener("selectionchange", handlers.onSelectionChange);
  }
  return () => {
    if (handlers.onBlur) target.removeEventListener("blur", handlers.onBlur);
    if (handlers.onInput) target.removeEventListener("input", handlers.onInput);
    if (handlers.onKeydown) target.removeEventListener("keydown", handlers.onKeydown);
    if (handlers.onSelectionSync) {
      target.removeEventListener("mouseup", handlers.onSelectionSync);
      target.removeEventListener("keyup", handlers.onSelectionSync);
      target.removeEventListener("click", handlers.onSelectionSync);
    }
    if (handlers.onSelectionChange) {
      doc?.removeEventListener("selectionchange", handlers.onSelectionChange);
    }
  };
}
