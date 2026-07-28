type WheelLikeEvent = {
  defaultPrevented?: boolean | undefined;
  deltaY?: unknown | undefined;
  deltaX?: unknown | undefined;
  preventDefault?: (() => void) | undefined;
};

type ScrollLikeElement = {
  scrollHeight: number;
  clientHeight: number;
  scrollTop?: unknown | undefined;
};

type ScrollLikeTarget = {
  scrollBy?: (options: { top: number; left: number; behavior: "auto" }) => void | undefined;
};

export function forwardWheelAtScrollableBoundary(
  event?: WheelLikeEvent | null | undefined,
  scrollEl?: ScrollLikeElement | null | undefined,
  options: { scrollTarget?: ScrollLikeTarget } = {}
): boolean {
  if (!event || event.defaultPrevented || !scrollEl) return false;
  const deltaY = Number(event.deltaY || 0);
  const deltaX = Number(event.deltaX || 0);
  if (!deltaY || Math.abs(deltaX) > Math.abs(deltaY)) return false;

  const maxScrollTop = Math.max(0, scrollEl.scrollHeight - scrollEl.clientHeight);
  const currentTop = Number(scrollEl.scrollTop || 0);
  const shouldForward =
    maxScrollTop <= 1 || (deltaY < 0 && currentTop <= 1) || (deltaY > 0 && currentTop >= maxScrollTop - 1);
  if (!shouldForward) return false;

  event.preventDefault?.();
  const scrollTarget = options.scrollTarget || window;
  scrollTarget?.scrollBy?.({ top: deltaY, left: 0, behavior: "auto" });
  return true;
}
