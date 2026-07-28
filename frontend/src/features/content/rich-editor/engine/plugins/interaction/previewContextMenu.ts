type PreviewContextMenuOptions = {
  deleteLabel?: string | undefined;
  onClose?: (() => void) | undefined;
  onDelete?: (() => void) | undefined;
};

export function mountPreviewContextMenu(
  doc: Document | null | undefined,
  event: MouseEvent | PointerEvent | null | undefined,
  options: PreviewContextMenuOptions = {}
): (() => void) | null {
  if (!doc?.body) return null;
  const menu = doc.createElement("div");
  menu.className = "pip-preview-context-menu";
  menu.innerHTML = `<button type="button" class="pip-preview-context-menu__button">${options.deleteLabel || "删除这个模块"}</button>`;
  const button = menu.querySelector("button");
  doc.body.appendChild(menu);

  const viewportWidth = Number(doc.defaultView?.innerWidth || 0);
  const viewportHeight = Number(doc.defaultView?.innerHeight || 0);
  const menuWidth = Number(menu.offsetWidth || 148);
  const menuHeight = Number(menu.offsetHeight || 48);
  const left = Math.max(12, Math.min(Number(event?.clientX || 0), Math.max(12, viewportWidth - menuWidth - 12)));
  const top = Math.max(12, Math.min(Number(event?.clientY || 0), Math.max(12, viewportHeight - menuHeight - 12)));
  menu.style.left = `${left}px`;
  menu.style.top = `${top}px`;

  let cleanup: (() => void) | null = null;
  const closeMenu = () => {
    cleanup?.();
    options.onClose?.();
  };
  const onButtonMouseDown = (menuEvent: MouseEvent) => {
    menuEvent.preventDefault();
    menuEvent.stopPropagation();
  };
  const onButtonClick = (menuEvent: MouseEvent) => {
    menuEvent.preventDefault();
    menuEvent.stopPropagation();
    closeMenu();
    options.onDelete?.();
  };
  const onPointerDown = (menuEvent: MouseEvent) => {
    if (!menu.contains(menuEvent.target as Node | null)) {
      closeMenu();
    }
  };
  const onKeydown = (menuEvent: KeyboardEvent) => {
    if (menuEvent.key === "Escape") {
      closeMenu();
    }
  };
  const onScroll = () => closeMenu();

  button?.addEventListener("mousedown", onButtonMouseDown, true);
  button?.addEventListener("click", onButtonClick, true);
  doc.addEventListener("mousedown", onPointerDown, true);
  doc.addEventListener("keydown", onKeydown, true);
  doc.addEventListener("scroll", onScroll, true);

  cleanup = () => {
    button?.removeEventListener("mousedown", onButtonMouseDown, true);
    button?.removeEventListener("click", onButtonClick, true);
    doc.removeEventListener("mousedown", onPointerDown, true);
    doc.removeEventListener("keydown", onKeydown, true);
    doc.removeEventListener("scroll", onScroll, true);
    menu.remove();
    cleanup = null;
  };
  return cleanup;
}
