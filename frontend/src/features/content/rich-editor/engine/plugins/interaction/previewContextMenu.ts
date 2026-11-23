import { h, render } from "vue";
import { Expand, Shrink, Sparkles, Trash2 } from "lucide-vue-next";

type PreviewContextMenuOptions = {
  actions?: ReadonlyArray<{ label: string; run: () => void }> | undefined;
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
  const actions = [...(options.actions || []), { label: options.deleteLabel || "删除这个模块", run: options.onDelete }];
  for (const [index, { label }] of actions.entries()) {
    const button = doc.createElement("button");
    button.type = "button";
    button.className = "pip-preview-context-menu__button";
    const icon = index === actions.length - 1 ? Trash2 : label === "缩写" ? Shrink : label === "段落扩写" ? Expand : Sparkles;
    render(h(icon, { size: 15, 'stroke-width': 1.6, 'aria-hidden': 'true' }), button);
    button.append(doc.createTextNode(label));
    menu.append(button);
  }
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
    const button = (menuEvent.target as Element)?.closest?.('button');
    const action = button && actions[Array.from(menu.children).indexOf(button)];
    if (!action) return;
    menuEvent.preventDefault();
    menuEvent.stopPropagation();
    closeMenu();
    action.run?.();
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

  menu.addEventListener("mousedown", onButtonMouseDown, true);
  menu.addEventListener("click", onButtonClick, true);
  doc.addEventListener("mousedown", onPointerDown, true);
  doc.addEventListener("keydown", onKeydown, true);
  doc.addEventListener("scroll", onScroll, true);

  cleanup = () => {
    menu.removeEventListener("mousedown", onButtonMouseDown, true);
    menu.removeEventListener("click", onButtonClick, true);
    doc.removeEventListener("mousedown", onPointerDown, true);
    doc.removeEventListener("keydown", onKeydown, true);
    doc.removeEventListener("scroll", onScroll, true);
    for (const button of menu.children) render(null, button);
    menu.remove();
    cleanup = null;
  };
  return cleanup;
}
