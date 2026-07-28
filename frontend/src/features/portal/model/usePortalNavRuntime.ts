type PortalNavHeroState = {
  progress: number;
  inHeroRange: boolean;
};

type PortalNavUpdateOptions = {
  skipSectionRead?: boolean;
};

export type PortalNavRuntime = {
  cleanup: () => void;
  update: (options?: PortalNavUpdateOptions) => void;
};

export function mountPortalNavRuntime(root: HTMLElement, readHeroState: () => PortalNavHeroState): PortalNavRuntime {
  const cleanupCallbacks: Array<() => void> = [];
  const nav = root.querySelector<HTMLElement>("#siteNav");

  if (!nav) {
    return {
      cleanup: () => cleanupCallbacks.splice(0).forEach((cleanup) => cleanup()),
      update: () => {},
    };
  }

  const navSections = Array.from(root.querySelectorAll<HTMLElement>("[data-nav]"));
  let lastScrollY = window.scrollY;

  const readNavTone = (skipSectionRead: boolean): string => {
    if (skipSectionRead) return "dark";

    const navSampleY = Math.min(window.innerHeight - 1, window.innerWidth <= 900 ? 68 : 82);
    for (const section of navSections) {
      const rect = section.getBoundingClientRect();
      if (rect.top <= navSampleY && rect.bottom > navSampleY) {
        return section.dataset["nav"] ?? "dark";
      }
    }

    return "dark";
  };

  const update = (options: PortalNavUpdateOptions = {}) => {
    const y = window.scrollY;
    const goingDown = y > lastScrollY + 6;
    const goingUp = y < lastScrollY - 6;
    const heroState = readHeroState();
    const skipSectionRead = options.skipSectionRead ?? heroState.inHeroRange;
    const tone = readNavTone(skipSectionRead);

    if (goingDown && y > 8) {
      nav.classList.add("is-hidden");
    } else if (goingUp || y < 8) {
      nav.classList.remove("is-hidden");
    }

    nav.classList.toggle("is-glass", y > 90);
    nav.classList.toggle("is-light", tone === "light");
    if (heroState.progress > 0.12) nav.classList.add("is-glass");
    lastScrollY = y;
  };

  const handleScroll = () => update();
  window.addEventListener("scroll", handleScroll, { passive: true });
  cleanupCallbacks.push(() => window.removeEventListener("scroll", handleScroll));
  update();

  return {
    cleanup: () => cleanupCallbacks.splice(0).forEach((cleanup) => cleanup()),
    update,
  };
}
