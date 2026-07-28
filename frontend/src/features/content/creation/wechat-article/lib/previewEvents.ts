type ShortcutEvent = {
  key?: unknown | undefined;
  metaKey?: unknown | undefined;
  ctrlKey?: unknown | undefined;
  altKey?: unknown | undefined;
};

type OutsideSelectionEvent = {
  defaultPrevented?: unknown | undefined;
  target?: unknown | undefined;
};

type NativeTextFieldOptions = {
  inlineEditNode?: unknown | undefined;
};

const OUTSIDE_INTERACTIVE_SELECTOR = [
  "a[href]",
  "button",
  "input",
  "textarea",
  "select",
  "label",
  "[contenteditable='true']",
  "[role='button']",
  "[role='checkbox']",
  "[role='menuitem']",
  "[role='option']",
  "[role='radio']",
  "[role='switch']",
  "[role='tab']",
  "button",
  "input",
  "select",
  "textarea",
].join(",");

const OUTSIDE_FLOATING_LAYER_SELECTOR = ["[role='dialog']", "[data-floating-layer='true']"].join(",");
const OUTSIDE_SELECTION_SURFACE_SELECTOR = [
  ".rte-toolbar-stack",
  ".rte-toolbar-panel",
  ".preview-editor-modal-footer",
].join(",");

function isDomElement(node: unknown): node is Element {
  return Boolean(node && (node as { nodeType?: unknown }).nodeType === 1);
}

export function shortcutTargetElement(target: unknown): Element | null {
  if (isDomElement(target)) return target;
  return (target as { parentElement?: Element | null } | null | undefined)?.parentElement || null;
}

export function normalizedShortcutKey(event: ShortcutEvent | null | undefined): string {
  return String(event?.key || "").toLowerCase();
}

export function usesPrimaryShortcutModifier(event: ShortcutEvent | null | undefined): boolean {
  return Boolean(event?.metaKey || event?.ctrlKey) && !event?.altKey;
}

export function shouldKeepPreviewSelectionForOutsideEvent(
  event: OutsideSelectionEvent | null | undefined,
  selectors: string[] = []
): boolean {
  if (event?.defaultPrevented) return true;
  const target = shortcutTargetElement(event?.target);
  if (!target || typeof target.closest !== "function") return true;
  if (target.closest(OUTSIDE_INTERACTIVE_SELECTOR)) return true;
  if (target.closest(OUTSIDE_FLOATING_LAYER_SELECTOR)) return true;
  if (target.closest(OUTSIDE_SELECTION_SURFACE_SELECTOR)) return true;
  const matchedSelector = selectors.find((selector) => Boolean(target.closest?.(selector)));
  if (!matchedSelector) return false;
  return Boolean(target.closest(OUTSIDE_INTERACTIVE_SELECTOR));
}

export function isNativeTextFieldTarget(target: unknown, options: NativeTextFieldOptions = {}): boolean {
  const node = shortcutTargetElement(target);
  const inlineEditNode = options.inlineEditNode;
  if (!isDomElement(node)) return false;
  if (
    isDomElement(inlineEditNode) &&
    inlineEditNode.contains(node) &&
    (inlineEditNode as HTMLElement).isContentEditable
  ) {
    return true;
  }
  if (node.matches?.("[data-preview-source-role], [data-preview-source-index]")) return false;
  const tagName = String(node.tagName || "").toLowerCase();
  if (tagName === "textarea" || tagName === "select") return true;
  if (tagName === "input") {
    const type = String(node.getAttribute("type") || "").toLowerCase();
    return !["button", "checkbox", "color", "file", "hidden", "image", "radio", "range", "reset", "submit"].includes(
      type
    );
  }
  return Boolean((node as HTMLElement).isContentEditable);
}
