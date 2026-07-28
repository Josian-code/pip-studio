type FocusableElement = Element & {
  focus?: ((options?: FocusOptions) => void) | undefined;
};

type NativeCopyOptions = {
  beforeSelect?: (() => void) | undefined;
  afterCopy?: (() => void) | undefined;
};

export function hasCopyableContent(node: Element | null | undefined): boolean {
  if (!node) return false;
  const elementText = "innerText" in node ? node.innerText : node.textContent;
  return Boolean(
    String(elementText || node.textContent || "").trim() || node.querySelector?.("img, svg, table, pre, hr")
  );
}

export function copyNodeContentsNative(node: HTMLElement | null | undefined, options: NativeCopyOptions = {}): boolean {
  const doc = node?.ownerDocument;
  const win = doc?.defaultView || window;
  const selection = win?.getSelection?.();
  if (!doc?.createRange || !selection || !node) return false;

  const savedRanges = [];
  for (let index = 0; index < selection.rangeCount; index += 1) {
    savedRanges.push(selection.getRangeAt(index).cloneRange());
  }
  const activeElement = doc.activeElement as FocusableElement | null;
  const scrollX = win.scrollX || 0;
  const scrollY = win.scrollY || 0;

  try {
    options.beforeSelect?.();
    win.focus?.();
    if (typeof node.focus === "function") {
      node.focus({ preventScroll: true });
    }
    const range = doc.createRange();
    range.selectNodeContents(node);
    selection.removeAllRanges();
    selection.addRange(range);
    return Boolean(doc.execCommand?.("copy"));
  } catch (error) {
    return false;
  } finally {
    selection.removeAllRanges();
    savedRanges.forEach((range) => selection.addRange(range));
    if (activeElement && typeof activeElement.focus === "function") {
      try {
        activeElement.focus({ preventScroll: true });
      } catch {
        // Restoring focus is best-effort after native copy.
      }
    }
    win.scrollTo?.(scrollX, scrollY);
    options.afterCopy?.();
  }
}
