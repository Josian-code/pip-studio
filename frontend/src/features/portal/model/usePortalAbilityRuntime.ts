export function mountPortalAbilityRuntime(root: HTMLElement): () => void {
  const cleanupCallbacks: Array<() => void> = [];
  const abilityRail = root.querySelector<HTMLElement>("#abilityRail");
  const abilityPrev = root.querySelector<HTMLButtonElement>("#abilityPrev");
  const abilityNext = root.querySelector<HTMLButtonElement>("#abilityNext");
  const abilityPageCount = root.querySelector<HTMLElement>("#abilityPageCount");

  if (!abilityRail || !abilityPrev || !abilityNext || !abilityPageCount) {
    return () => cleanupCallbacks.splice(0).forEach((cleanup) => cleanup());
  }

  let abilityDragStartX = 0;
  let abilityDragStartScrollLeft = 0;
  let abilityDragging = false;
  let abilityDidDrag = false;

  const abilityPageTotal = () => Math.max(1, Math.ceil(abilityRail.scrollWidth / Math.max(1, abilityRail.clientWidth)));
  const abilityPageStep = () => Math.max(1, abilityRail.clientWidth * 0.82);
  const updateAbilityPager = () => {
    const total = abilityPageTotal();
    const page = Math.min(total - 1, Math.round(abilityRail.scrollLeft / abilityPageStep()));
    abilityPageCount.textContent = page + 1 + " / " + total;
  };
  const abilityPrevClick = () => {
    const total = abilityPageTotal();
    const current = Math.min(total - 1, Math.round(abilityRail.scrollLeft / abilityPageStep()));
    const prev = current - 1 < 0 ? total - 1 : current - 1;
    abilityRail.scrollTo({ left: prev * abilityPageStep(), behavior: "smooth" });
  };
  const abilityNextClick = () => {
    const total = abilityPageTotal();
    const current = Math.min(total - 1, Math.round(abilityRail.scrollLeft / abilityPageStep()));
    const next = current + 1 >= total ? 0 : current + 1;
    abilityRail.scrollTo({ left: next * abilityPageStep(), behavior: "smooth" });
  };
  const abilityScroll = () => window.requestAnimationFrame(updateAbilityPager);
  const abilityWheel = (event: WheelEvent) => {
    const deltaX = event.deltaX;
    if (Math.abs(deltaX) <= Math.abs(event.deltaY) || Math.abs(deltaX) < 1) return;

    const maxScrollLeft = abilityRail.scrollWidth - abilityRail.clientWidth;
    if (maxScrollLeft <= 0) return;

    const atStart = abilityRail.scrollLeft <= 0;
    const atEnd = abilityRail.scrollLeft >= maxScrollLeft - 1;
    if ((deltaX < 0 && atStart) || (deltaX > 0 && atEnd)) return;

    event.preventDefault();
    abilityRail.scrollLeft += deltaX;
  };
  const finishAbilityDrag = (event: PointerEvent) => {
    if (!abilityDragging) return;
    abilityDragging = false;
    abilityRail.classList.remove("is-pointer-down");
    abilityRail.classList.remove("is-dragging");
    if (abilityRail.hasPointerCapture(event.pointerId)) {
      abilityRail.releasePointerCapture(event.pointerId);
    }
    updateAbilityPager();
    window.setTimeout(() => {
      abilityDidDrag = false;
    }, 0);
  };
  const abilityPointerDown = (event: PointerEvent) => {
    if (event.pointerType !== "mouse") return;
    if (event.pointerType === "mouse" && event.button !== 0) return;
    abilityDragging = true;
    abilityDidDrag = false;
    abilityDragStartX = event.clientX;
    abilityDragStartScrollLeft = abilityRail.scrollLeft;
    abilityRail.classList.add("is-pointer-down");
    abilityRail.setPointerCapture(event.pointerId);
  };
  const abilityPointerMove = (event: PointerEvent) => {
    if (!abilityDragging) return;
    const deltaX = event.clientX - abilityDragStartX;
    if (Math.abs(deltaX) > 4) {
      abilityDidDrag = true;
      abilityRail.classList.add("is-dragging");
      event.preventDefault();
    }
    abilityRail.scrollLeft = abilityDragStartScrollLeft - deltaX;
  };
  const abilityClick = (event: MouseEvent) => {
    if (!abilityDidDrag) return;
    event.preventDefault();
    event.stopPropagation();
  };

  abilityPrev.addEventListener("click", abilityPrevClick);
  abilityNext.addEventListener("click", abilityNextClick);
  abilityRail.addEventListener("wheel", abilityWheel, { passive: false });
  abilityRail.addEventListener("scroll", abilityScroll, { passive: true });
  abilityRail.addEventListener("pointerdown", abilityPointerDown);
  abilityRail.addEventListener("pointermove", abilityPointerMove);
  abilityRail.addEventListener("pointerup", finishAbilityDrag);
  abilityRail.addEventListener("pointercancel", finishAbilityDrag);
  abilityRail.addEventListener("lostpointercapture", finishAbilityDrag);
  abilityRail.addEventListener("click", abilityClick, true);
  window.addEventListener("resize", updateAbilityPager);

  cleanupCallbacks.push(() => {
    abilityPrev.removeEventListener("click", abilityPrevClick);
    abilityNext.removeEventListener("click", abilityNextClick);
    abilityRail.removeEventListener("wheel", abilityWheel);
    abilityRail.removeEventListener("scroll", abilityScroll);
    abilityRail.removeEventListener("pointerdown", abilityPointerDown);
    abilityRail.removeEventListener("pointermove", abilityPointerMove);
    abilityRail.removeEventListener("pointerup", finishAbilityDrag);
    abilityRail.removeEventListener("pointercancel", finishAbilityDrag);
    abilityRail.removeEventListener("lostpointercapture", finishAbilityDrag);
    abilityRail.removeEventListener("click", abilityClick, true);
    window.removeEventListener("resize", updateAbilityPager);
  });
  updateAbilityPager();

  return () => cleanupCallbacks.splice(0).forEach((cleanup) => cleanup());
}
