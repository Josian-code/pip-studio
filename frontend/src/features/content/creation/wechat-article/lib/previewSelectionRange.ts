type CaretPositionLike = {
  offsetNode?: Node | null | undefined;
  offset?: number | undefined;
};

type PointRangeDocument = Document & {
  caretRangeFromPoint?: ((x: number, y: number) => Range | null) | undefined;
  caretPositionFromPoint?: ((x: number, y: number) => CaretPositionLike | null) | undefined;
};

type RangeEndpointSnapshot = {
  path: number[];
  offset: number;
};

function isDomNode(node: unknown): node is Node {
  return Boolean(node && typeof node === "object" && typeof (node as Node).nodeType === "number");
}

function isDomElement(node: unknown): node is Element {
  return isDomNode(node) && node.nodeType === 1;
}

function snapshotPath(endpoint: unknown): unknown[] {
  const path = endpoint && typeof endpoint === "object" ? (endpoint as { path?: unknown }).path : null;
  return Array.isArray(path) ? path : [];
}

function snapshotOffset(endpoint: unknown): unknown {
  return endpoint && typeof endpoint === "object" ? (endpoint as { offset?: unknown }).offset : 0;
}

export function placeCaretAtEnd(element: unknown): void {
  const doc = isDomElement(element) ? element.ownerDocument : null;
  const selection = doc?.defaultView?.getSelection?.();
  if (!selection || !isDomElement(element)) return;
  if (!doc) return;
  const range = doc.createRange();
  range.selectNodeContents(element);
  range.collapse(false);
  selection.removeAllRanges();
  selection.addRange(range);
}

export function firstTextNodeInside(node: unknown): Text | null {
  if (!isDomNode(node)) return null;
  if (node.nodeType === 3) return String(node.textContent || "").trim() ? (node as Text) : null;
  for (const child of Array.from(node.childNodes || [])) {
    const found = firstTextNodeInside(child);
    if (found) return found;
  }
  return null;
}

export function lastTextNodeInside(node: unknown): Text | null {
  if (!isDomNode(node)) return null;
  if (node.nodeType === 3) return String(node.textContent || "").trim() ? (node as Text) : null;
  const children = Array.from(node.childNodes || []);
  for (let index = children.length - 1; index >= 0; index -= 1) {
    const found = lastTextNodeInside(children[index]);
    if (found) return found;
  }
  return null;
}

export function placeCaretAtLastTextEnd(element: unknown): boolean {
  const text = lastTextNodeInside(element);
  const doc = isDomElement(element) ? element.ownerDocument : null;
  const selection = doc?.defaultView?.getSelection?.();
  if (!text || !selection || !doc) return false;
  const range = doc.createRange();
  range.setStart(text, String(text.textContent || "").length);
  range.collapse(true);
  selection.removeAllRanges();
  selection.addRange(range);
  return true;
}

export function imageCaptionCaretInfo(element: unknown): {
  image: HTMLImageElement;
  anchor: ChildNode | null;
  text: Text | null;
} | null {
  if (!isDomElement(element)) return null;
  const image = element.querySelector("img");
  if (!image) return null;
  let anchor: ChildNode | null = image.nextSibling;
  while (anchor) {
    const text = firstTextNodeInside(anchor);
    if (text && String(text.textContent || "").length) {
      return { image, anchor, text };
    }
    anchor = anchor.nextSibling;
  }
  return { image, anchor: null, text: null };
}

export function placeCaretAtImageCaptionStart(element: unknown): boolean {
  const info = imageCaptionCaretInfo(element);
  const doc = isDomElement(element) ? element.ownerDocument : null;
  const selection = doc?.defaultView?.getSelection?.();
  if (!info || !selection || !doc) return false;
  const range = doc.createRange();
  if (info.text) {
    range.setStart(info.text, 0);
  } else {
    range.setStartAfter(info.image);
  }
  range.collapse(true);
  selection.removeAllRanges();
  selection.addRange(range);
  return true;
}

export function placeCaretAtFirstTextStart(element: unknown): boolean {
  const text = firstTextNodeInside(element);
  const doc = isDomElement(element) ? element.ownerDocument : null;
  const selection = doc?.defaultView?.getSelection?.();
  if (!text || !selection || !doc) return false;
  const range = doc.createRange();
  range.setStart(text, 0);
  range.collapse(true);
  selection.removeAllRanges();
  selection.addRange(range);
  return true;
}

export function isCaretAtImageCaptionStart(element: unknown): boolean {
  const range = getPreviewInlineRange(element);
  if (!range || !range.collapsed) return false;
  const info = imageCaptionCaretInfo(element);
  if (!info) return false;
  if (info.text && range.startContainer === info.text && range.startOffset === 0) return true;
  if (info.anchor && range.startContainer === info.anchor && range.startOffset === 0) return true;
  if (info.anchor?.parentNode && range.startContainer === info.anchor.parentNode) {
    return Array.from(info.anchor.parentNode.childNodes || []).indexOf(info.anchor) === range.startOffset;
  }
  return false;
}

export function createPreviewCaretRangeFromPoint(
  doc: PointRangeDocument | null | undefined,
  clientX: unknown,
  clientY: unknown
): Range | null {
  const x = Number(clientX);
  const y = Number(clientY);
  if (!doc || !Number.isFinite(x) || !Number.isFinite(y)) return null;
  if (typeof doc.caretRangeFromPoint === "function") {
    return doc.caretRangeFromPoint(x, y);
  }
  if (typeof doc.caretPositionFromPoint === "function") {
    const position = doc.caretPositionFromPoint(x, y);
    if (position?.offsetNode) {
      const range = doc.createRange();
      range.setStart(position.offsetNode, position.offset || 0);
      range.collapse(true);
      return range;
    }
  }
  return null;
}

export function childNodePathFromRoot(root: unknown, node: unknown): number[] | null {
  if (!isDomNode(root) || !isDomNode(node)) return null;
  const path: number[] = [];
  let current: Node | null = node;
  while (current && current !== root) {
    const parent: Node | null = current.parentNode;
    if (!parent) return null;
    const index = Array.from(parent.childNodes || []).findIndex((child) => child === current);
    if (index < 0) return null;
    path.unshift(index);
    current = parent;
  }
  return current === root ? path : null;
}

export function childNodeFromPath(root: unknown, path: unknown[] | null | undefined): Node | null {
  if (!isDomNode(root)) return null;
  let current: Node | null = root;
  for (const rawIndex of path || []) {
    const index = Number(rawIndex);
    if (!current?.childNodes || !Number.isFinite(index)) return null;
    current = current.childNodes[index] || null;
    if (!current) return null;
  }
  return current;
}

export function previewRangeEndpointSnapshot(
  root: unknown,
  container: unknown,
  offset: unknown
): RangeEndpointSnapshot | null {
  const path = childNodePathFromRoot(root, container);
  if (!path) return null;
  return {
    path,
    offset: Math.max(0, Number(offset) || 0),
  };
}

export function restoreRangeEndpoint(
  root: unknown,
  endpoint: unknown
): {
  node: Node;
  offset: number;
} | null {
  const node = childNodeFromPath(root, snapshotPath(endpoint));
  if (!node) return null;
  const maxOffset = node.nodeType === 3 ? String(node.textContent || "").length : Number(node.childNodes?.length || 0);
  return {
    node,
    offset: Math.min(Math.max(0, Number(snapshotOffset(endpoint)) || 0), maxOffset),
  };
}

export function rangeBelongsToNode(range: Range | null | undefined, node: unknown): boolean {
  if (!range || !isDomElement(node)) return false;
  return node.contains(range.startContainer) && node.contains(range.endContainer);
}

export function getPreviewInlineRange(node: unknown): Range | null {
  const selection = isDomElement(node) ? node.ownerDocument?.defaultView?.getSelection?.() : null;
  if (!selection || !selection.rangeCount) return null;
  const range = selection.getRangeAt(0);
  return rangeBelongsToNode(range, node) ? range.cloneRange() : null;
}

export function createNodeContentsRange(node: unknown): Range | null {
  const doc = isDomElement(node) ? node.ownerDocument : null;
  if (!doc || !isDomElement(node)) return null;
  const range = doc.createRange();
  range.selectNodeContents(node);
  return range;
}

export function createNodeEndRange(node: unknown): Range | null {
  const doc = isDomElement(node) ? node.ownerDocument : null;
  if (!doc || !isDomElement(node)) return null;
  const range = doc.createRange();
  range.selectNodeContents(node);
  range.collapse(false);
  return range;
}
