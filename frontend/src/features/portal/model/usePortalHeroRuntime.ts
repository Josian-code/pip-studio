import { gsap } from "gsap";
import { ScrollTrigger } from "gsap/ScrollTrigger";
import WheelGestures from "wheel-gestures";

import { createPortalWheelNavigator, isPortalHorizontalWheelGesture } from "../lib/createPortalWheelNavigator";

const HERO_INITIAL_INDEX = 3;
const HERO_KEY_NAV_COOLDOWN_MS = 360;
const HERO_KEY_STUCK_RELEASE_MS = 1400;
const HERO_SCROLL_SCRUB_IDLE_MS = 280;
const HERO_SCROLL_SCRUB_SMOOTHING = 0.38;
const HERO_FINAL_FRAME_LOCK_PROGRESS = 0.992;
// The card reaches max size when the background slogan reaches the target position, then the next section takes over.
const HERO_EXPANSION_COMPLETE_PROGRESS = 1;
const HERO_CARD_NAVIGATION_PROGRESS_LIMIT = 0.5;
const HERO_ACTIVE_SCALE_START = 0;
const HERO_ACTIVE_SCALE_DURATION = 1;
const HERO_DETAIL_MEDIA_START = 0.68;
const HERO_DETAIL_MEDIA_DURATION = 0.2;
const HERO_DETAIL_CONTENT_START = 0.8;
const HERO_DETAIL_CONTENT_DURATION = 0.19;
const HERO_SHELL_REVEAL_START = 0.58;
const HERO_SHELL_REVEAL_DURATION = 0.22;
const HERO_DETAIL_LAYOUT_MORPH_START = HERO_SHELL_REVEAL_START;
const HERO_DETAIL_LAYOUT_MORPH_DURATION = 0.14;
const HERO_FINAL_HOLD_VIEWPORT_RATIO = 0;
const HERO_INITIAL_COPY_TOP_RATIO = 0.142;
const HERO_INITIAL_SLOGAN_TOP_RATIO = 0.84;
const HERO_INITIAL_CARD_SLOGAN_GAP_PX = 34;
const HERO_FINAL_BREATHING_MIN_PX = 52;
const HERO_FINAL_BREATHING_MAX_RATIO = 0.2;
const HERO_CANVAS_SLOGAN_DETAIL_GAP_PX = 18;
const HERO_DETAIL_ASPECT_RATIO = 1.6;
const HERO_STICKY_MIN_HEIGHT_DESKTOP = 760;
const HERO_STICKY_MIN_HEIGHT_MOBILE = 700;
const HERO_ENTRANCE_DURATION_MS = 1380;
const HERO_ENTRANCE_CENTER_DURATION = 0.36;
const HERO_ENTRANCE_SIDE_STEP = 0.15;
const HERO_ENTRANCE_SIDE_WINDOW = 0.58;

const handledHeroKeyboardEvents = new WeakSet<KeyboardEvent>();

gsap.registerPlugin(ScrollTrigger);

type PortalHeroNavUpdatePayload = {
  progress: number;
  inHeroRange: boolean;
  skipSectionRead?: boolean;
};

type PortalHeroRuntimeOptions = {
  onNavUpdate?: (payload: PortalHeroNavUpdatePayload) => void;
};

function clamp(value: number, min: number, max: number): number {
  return Math.min(Math.max(value, min), max);
}

function lerp(a: number, b: number, t: number): number {
  return a + (b - a) * t;
}

function smooth(t: number): number {
  return t * t * (3 - 2 * t);
}

export function mountPortalHeroRuntime(
  root: HTMLElement,
  reduceMotionQuery: MediaQueryList,
  options: PortalHeroRuntimeOptions = {}
): () => void {
  const cleanupCallbacks: Array<() => void> = [];

  const hero = root.querySelector<HTMLElement>("#hero");
  const heroStage = root.querySelector<HTMLElement>("#heroStage");
  const heroCopy = root.querySelector<HTMLElement>("#heroCopy");
  const heroSlogan = root.querySelector<HTMLElement>("#heroSlogan");
  const heroCards = root.querySelector<HTMLElement>("#heroCards");
  const cards = Array.from(root.querySelectorAll<HTMLElement>(".hero-card"));
  const abilitiesForHero = root.querySelector<HTMLElement>("#abilities");
  const abilityTitleForHero = root.querySelector<HTMLElement>("#abilityTitle");
  const abilityRailForHero = root.querySelector<HTMLElement>("#abilityRail");

  if (!hero || !heroStage || !heroCopy || !heroSlogan || !heroCards || cards.length === 0) {
    return () => cleanupCallbacks.splice(0).forEach((cleanup) => cleanup());
  }

  const rootEl = root;
  const heroEl = hero;
  const heroStageEl = heroStage;
  const heroCopyEl = heroCopy;
  const heroSloganEl = heroSlogan;
  const heroCardsEl = heroCards;
  const abilitiesForHeroEl = abilitiesForHero;
  const abilityTitleForHeroEl = abilityTitleForHero;
  const abilityRailForHeroEl = abilityRailForHero;
  const heroStickyEl = heroStageEl.closest<HTMLElement>(".hero-sticky");
  let activeIndex = Math.min(HERO_INITIAL_INDEX, cards.length - 1);
  let dragStartX = 0;
  let dragDelta = 0;
  let dragging = false;
  let didDragHero = false;
  let ticking = false;
  let animationFrame = 0;
  let scrubTimer = 0;
  let lastHeroFinal = false;
  let nextUpdateShouldScrub = true;
  let heroScrollRange = 1;
  let heroProgressRange = 1;
  const heroScrollState = { progress: 0 };
  let heroScrollTween: gsap.core.Tween | null = null;
  let targetHeroProgress = 0;
  let renderedHeroProgress = 0;
  let pressedHeroNavKey: string | null = null;
  let lastKeyNavAt = 0;
  let keyNavUnlockTimer = 0;
  let heroEntranceStartedAt = 0;
  let heroEntranceProgress = reduceMotionQuery.matches || window.scrollY > 8 ? 1 : 0;
  let heroTop = heroEl.offsetTop;
  let cachedStickyHeight = window.innerHeight;
  let cachedStageHalfW = 50;
  let cachedStageOffsetY = 0;
  let cachedStageY = "6.5svh";
  let cachedHeroBackgroundTravel = 0;
  let cachedHeroFinalWidthPx = window.innerWidth;
  let cachedHeroFinalHeightPx = window.innerHeight / 2;
  let cachedHeroFinalCardCenterY = window.innerHeight / 2;

  type HeroViewportMetrics = {
    vw: number;
    vh: number;
    isMobile: boolean;
  };

  type HeroInitialLayout = {
    sloganTop: number;
    sloganHeight: number;
    cardCenterY: number;
  };

  type HeroExpandedLayout = {
    widthPx: number;
    heightPx: number;
    stickyHeight: number;
    cardCenterY: number;
  };

  type HeroScrollGeometry = {
    stageHalfW: number;
    stageOffsetY: number;
    stageY: string;
    backgroundTravel: number;
    progressRange: number;
    scrollRange: number;
    totalHeight: number;
  };

  function readPx(value: string): number {
    const parsed = Number.parseFloat(value);
    return Number.isFinite(parsed) ? parsed : 0;
  }

  function readHeroViewportMetrics(): HeroViewportMetrics {
    const vw = Math.max(1, window.innerWidth);
    const vh = Math.max(1, window.innerHeight);
    return {
      vw,
      vh,
      isMobile: vw < 720,
    };
  }

  function resetHeroStickyHeight(isMobile: boolean): void {
    const baseStickyMinHeight = isMobile ? HERO_STICKY_MIN_HEIGHT_MOBILE : HERO_STICKY_MIN_HEIGHT_DESKTOP;
    heroEl.style.setProperty("--portal-hero-sticky-min-height", `${baseStickyMinHeight}px`);
    heroEl.style.height = `max(100svh, var(--portal-hero-sticky-min-height))`;
  }

  function readHeroStickyHeight(fallbackHeight: number): number {
    return heroStickyEl?.clientHeight || fallbackHeight;
  }

  function readAbilityRailCardSideInset(vw: number, isMobile: boolean): number {
    const isCompact = vw <= 1100;
    const fallback = isMobile ? 24 : isCompact ? 16 : clamp(128, vw * 0.13, 286);
    if (!abilityRailForHeroEl) return fallback;

    const railRect = abilityRailForHeroEl.getBoundingClientRect();
    const railStyle = window.getComputedStyle(abilityRailForHeroEl);
    const inset = railRect.left + readPx(railStyle.paddingLeft);
    const minInset = isMobile || isCompact ? 16 : 40;
    const maxInset = Math.max(isMobile ? 48 : isCompact ? 32 : 160, vw / 2 - (isMobile ? 136 : 260));
    return clamp(Number.isFinite(inset) ? inset : fallback, minInset, maxInset);
  }

  function readElementLayoutTopWithin(element: HTMLElement, ancestor: HTMLElement): number | null {
    let top = 0;
    let current: HTMLElement | null = element;
    while (current && current !== ancestor) {
      top += current.offsetTop;
      current = current.offsetParent as HTMLElement | null;
    }

    if (current === ancestor) return top;

    const elementTop = element.getBoundingClientRect().top;
    const ancestorTop = ancestor.getBoundingClientRect().top;
    const rectTop = elementTop - ancestorTop;
    return Number.isFinite(rectTop) ? rectTop : null;
  }

  function readAbilityTitleBreathingInset(stickyHeight: number, isMobile: boolean): number {
    const fallback = stickyHeight * (isMobile ? 0.09 : 0.085);
    const minInset = isMobile ? 48 : HERO_FINAL_BREATHING_MIN_PX;
    const maxInset = stickyHeight * HERO_FINAL_BREATHING_MAX_RATIO;
    if (!abilitiesForHeroEl || !abilityTitleForHeroEl) return clamp(fallback, minInset, maxInset);

    const measuredTop = readElementLayoutTopWithin(abilityTitleForHeroEl, abilitiesForHeroEl);
    const inset = measuredTop !== null && Number.isFinite(measuredTop) ? measuredTop : fallback;
    return clamp(inset, minInset, maxInset);
  }

  function measureExpandedHeroLayout(metrics: HeroViewportMetrics): HeroExpandedLayout {
    const sideInset = readAbilityRailCardSideInset(metrics.vw, metrics.isMobile);
    const widthPx = Math.max(1, metrics.vw - sideInset * 2);
    const heightPx = widthPx / HERO_DETAIL_ASPECT_RATIO;
    let stickyHeight = readHeroStickyHeight(metrics.vh);
    const breathingInset = readAbilityTitleBreathingInset(stickyHeight, metrics.isMobile);
    const requiredStickyHeight = Math.ceil(heightPx + breathingInset * 2);

    if (requiredStickyHeight > stickyHeight) {
      heroEl.style.setProperty("--portal-hero-sticky-min-height", `${requiredStickyHeight}px`);
      stickyHeight = readHeroStickyHeight(requiredStickyHeight);
    }

    return {
      widthPx,
      heightPx,
      stickyHeight,
      cardCenterY: stickyHeight / 2,
    };
  }

  function measureInitialHeroLayout(metrics: HeroViewportMetrics): HeroInitialLayout {
    // Initial hero composition must stay tied to the visible viewport; the expanded detail canvas may grow taller.
    const initialLayoutHeight = metrics.vh;
    const copyTop = initialLayoutHeight * (metrics.isMobile ? 0.14 : HERO_INITIAL_COPY_TOP_RATIO);
    heroCopyEl.style.setProperty("--hero-copy-top", `${copyTop}px`);

    const copyBottom = copyTop + heroCopyEl.offsetHeight;
    const initialCenterCardHeight = clamp(
      (metrics.vw * (metrics.isMobile ? 0.88 : 0.44)) / 1.5,
      initialLayoutHeight * (metrics.isMobile ? 0.46 : 0.45),
      initialLayoutHeight * (metrics.isMobile ? 0.52 : 0.54)
    );
    const sloganHeight = heroSloganEl.offsetHeight;
    const preferredSloganTop = initialLayoutHeight * (metrics.isMobile ? 0.82 : HERO_INITIAL_SLOGAN_TOP_RATIO);
    const centeredSloganTop = copyBottom + initialCenterCardHeight + HERO_INITIAL_CARD_SLOGAN_GAP_PX * 2;
    const maxSloganTop = initialLayoutHeight - sloganHeight - (metrics.isMobile ? 24 : 36);
    const sloganTop = Math.min(maxSloganTop, Math.max(preferredSloganTop, centeredSloganTop));

    heroSloganEl.style.setProperty("--hero-slogan-top", `${sloganTop}px`);
    heroSloganEl.style.setProperty("--hero-slogan-bottom", "auto");

    return {
      sloganTop,
      sloganHeight,
      cardCenterY: (copyBottom + sloganTop) / 2,
    };
  }

  function measureHeroScrollGeometry(
    metrics: HeroViewportMetrics,
    initialLayout: HeroInitialLayout,
    expandedLayout: HeroExpandedLayout
  ): HeroScrollGeometry {
    const detailTopInCanvas = initialLayout.sloganTop + initialLayout.sloganHeight + HERO_CANVAS_SLOGAN_DETAIL_GAP_PX;
    const detailCenterInCanvas = detailTopInCanvas + expandedLayout.heightPx / 2;
    const backgroundTravel = Math.max(1, detailCenterInCanvas - expandedLayout.cardCenterY);
    const scrollRange = backgroundTravel + metrics.vh * HERO_FINAL_HOLD_VIEWPORT_RATIO;
    const stageOffsetY = initialLayout.cardCenterY - expandedLayout.stickyHeight / 2;

    return {
      stageHalfW: ((heroCardsEl.clientWidth || metrics.vw) / 2 / metrics.vw) * 100,
      stageOffsetY,
      stageY: `${stageOffsetY}px`,
      backgroundTravel,
      progressRange: backgroundTravel,
      scrollRange,
      totalHeight: expandedLayout.stickyHeight + scrollRange,
    };
  }

  function applyHeroMetrics(expandedLayout: HeroExpandedLayout, scrollGeometry: HeroScrollGeometry): void {
    cachedStickyHeight = expandedLayout.stickyHeight;
    cachedStageHalfW = scrollGeometry.stageHalfW;
    cachedStageOffsetY = scrollGeometry.stageOffsetY;
    cachedStageY = scrollGeometry.stageY;
    cachedHeroBackgroundTravel = scrollGeometry.backgroundTravel;
    cachedHeroFinalWidthPx = expandedLayout.widthPx;
    cachedHeroFinalHeightPx = expandedLayout.heightPx;
    cachedHeroFinalCardCenterY = expandedLayout.cardCenterY;
    heroProgressRange = scrollGeometry.progressRange;
    heroScrollRange = scrollGeometry.scrollRange;
    heroEl.style.height = `${scrollGeometry.totalHeight}px`;
  }

  function refreshHeroMetrics(): void {
    const metrics = readHeroViewportMetrics();
    resetHeroStickyHeight(metrics.isMobile);
    heroTop = heroEl.offsetTop;

    const expandedLayout = measureExpandedHeroLayout(metrics);
    const initialLayout = measureInitialHeroLayout(metrics);
    const scrollGeometry = measureHeroScrollGeometry(metrics, initialLayout, expandedLayout);
    applyHeroMetrics(expandedLayout, scrollGeometry);
  }

  function heroLocalScroll(): number {
    return window.scrollY - heroTop;
  }

  function heroProgress(): number {
    return clamp(heroLocalScroll() / Math.max(1, heroProgressRange * HERO_EXPANSION_COMPLETE_PROGRESS), 0, 1);
  }

  function shouldLayoutHero(): boolean {
    const scroll = heroLocalScroll();
    return scroll >= 0 && scroll <= heroScrollRange;
  }

  function canNavigateHeroCards(): boolean {
    return heroProgress() <= HERO_CARD_NAVIGATION_PROGRESS_LIMIT;
  }

  function normalizeHeroIndex(index: number): number {
    return ((index % cards.length) + cards.length) % cards.length;
  }

  function setActiveHeroIndex(index: number): void {
    activeIndex = normalizeHeroIndex(index);
  }

  function createHeroWheelGestureHandler(): void {
    const heroWheelNavigator = createPortalWheelNavigator();
    const wheelGestures = WheelGestures({ preventWheelAction: false });
    const unobserveHeroStage = wheelGestures.observe(heroStageEl);
    const offWheel = wheelGestures.on("wheel", (state) => {
      const canNavigate = canNavigateHeroCards();
      if (canNavigate && isPortalHorizontalWheelGesture(state)) {
        state.event.preventDefault?.();
      }
      const deltaX = heroWheelNavigator.readNavigationDeltaX(state);
      if (deltaX === null) {
        return;
      }
      if (dragging || !canNavigate) return;

      finishHeroEntrance();
      setActiveHeroIndex(activeIndex + (deltaX > 0 ? -1 : 1));
      dragDelta = 0;
      requestUpdate({ scrub: false });
    });

    cleanupCallbacks.push(() => {
      offWheel();
      unobserveHeroStage();
    });
  }

  function cardOffset(index: number, centerIndex = activeIndex): number {
    const total = cards.length;
    let offset = index - centerIndex;
    if (offset > total / 2) offset -= total;
    if (offset < -total / 2) offset += total;
    return offset;
  }

  function circularCardOffset(index: number, centerIndex: number): number {
    const total = cards.length;
    return ((((index - centerIndex + total / 2) % total) + total) % total) - total / 2;
  }

  type Pose = {
    x: number;
    y: number;
    rotate: number;
    opacity: number;
    z: number;
    width: number;
    height: number;
  };

  type HeroDragLayout = {
    dragStep: number;
    releaseThreshold: number;
  };

  type HeroExpandedFrame = {
    x: number;
    y: number;
    width: number;
    height: number;
  };

  type HeroLayoutMetrics = {
    vw: number;
    vh: number;
    isMobile: boolean;
    stageHalfW: number;
    stageY: string;
    stageOffsetY: number;
    stickyHeight: number;
  };

  function mixPose(from: Pose, to: Pose, amount: number): Pose {
    return {
      x: lerp(from.x, to.x, amount),
      y: lerp(from.y, to.y, amount),
      rotate: lerp(from.rotate, to.rotate, amount),
      opacity: lerp(from.opacity, to.opacity, amount),
      z: lerp(from.z, to.z, amount),
      width: lerp(from.width, to.width, amount),
      height: lerp(from.height, to.height, amount),
    };
  }

  function heroCardHeightForWidth(
    widthVw: number,
    aspectRatio: number,
    minSvh: number,
    maxSvh: number,
    metrics: HeroLayoutMetrics
  ): number {
    return clamp(((metrics.vw * widthVw) / 100 / aspectRatio / metrics.vh) * 100, minSvh, maxSvh);
  }

  function readHeroLayoutMetrics(): HeroLayoutMetrics {
    const vw = Math.max(1, window.innerWidth);
    const vh = Math.max(1, window.innerHeight);
    const isMobile = vw < 720;

    return {
      vw,
      vh,
      isMobile,
      stageHalfW: cachedStageHalfW,
      stageY: cachedStageY,
      stageOffsetY: cachedStageOffsetY,
      stickyHeight: cachedStickyHeight,
    };
  }

  function getHeroPose(relative: number, metrics: HeroLayoutMetrics): Pose {
    const { isMobile, stageHalfW, vw } = metrics;
    const sign = relative < 0 ? -1 : 1;
    const abs = Math.abs(relative);
    const cardAspectRatio = 1.5;
    const centerW = 44;
    const centerH = heroCardHeightForWidth(centerW, cardAspectRatio, 45, 54, metrics);
    const sideScaleStart = 0.75;
    const sideScaleStep = 0.15;
    const sideScale1 = sideScaleStart;
    const sideScale2 = sideScaleStart - sideScaleStep;
    const sideScale3 = sideScaleStart - sideScaleStep * 2;
    const sideH1 = centerH * sideScale1;
    const sideH2 = centerH * sideScale2;
    const sideH3 = centerH * sideScale3;
    const sideW1 = centerW * sideScale1;
    const sideW2 = centerW * sideScale2;
    const sideW3 = centerW * sideScale3;
    const centerHalf = centerW / 2;
    const sideVisibleTotalW = stageHalfW - centerHalf;
    const sideVisibleBaseW = sideVisibleTotalW / 3;
    const sideVisibleStepW = 2.35;
    const nearVisibleW = sideVisibleBaseW + sideVisibleStepW;
    const farVisibleW = sideVisibleBaseW;
    const edgeVisibleW = sideVisibleBaseW - sideVisibleStepW;
    const nearRightEdge = centerHalf + nearVisibleW;
    const farRightEdge = nearRightEdge + farVisibleW;
    const edgeRightEdge = farRightEdge + edgeVisibleW;
    const sideX1 = (nearRightEdge - sideW1 / 2) / 100;
    const sideX2 = (farRightEdge - sideW2 / 2) / 100;
    const sideX3 = (edgeRightEdge - sideW3 / 2) / 100;
    const desktop = {
      center: { x: 0, y: 0, rotate: 0, opacity: 1, z: 90, width: centerW, height: centerH },
      near: { x: vw * sideX1 * sign, y: 0, rotate: 0, opacity: 1, z: 64, width: sideW1, height: sideH1 },
      far: { x: vw * sideX2 * sign, y: 0, rotate: 0, opacity: 0.9, z: 40, width: sideW2, height: sideH2 },
      edge: { x: vw * sideX3 * sign, y: 0, rotate: 0, opacity: 0.72, z: 18, width: sideW3, height: sideH3 },
      hidden: { x: vw * 0.5 * sign, y: 0, rotate: 0, opacity: 0, z: 4, width: 23, height: 28 },
    } satisfies Record<string, Pose>;
    const mobile: Pose[] = [
      { x: 0, y: 0, rotate: 0, opacity: 1, z: 90, width: 88, height: 52 },
      { x: vw * 0.54, y: 28, rotate: 0, opacity: 0.82, z: 58, width: 54, height: 42 },
      { x: vw * 0.82, y: 42, rotate: 0, opacity: 0.48, z: 34, width: 42, height: 34 },
      { x: vw * 1.08, y: 56, rotate: 0, opacity: 0, z: 12, width: 34, height: 28 },
      { x: vw * 1.24, y: 64, rotate: 0, opacity: 0, z: 4, width: 28, height: 24 },
    ];
    let pose: Pose;
    if (isMobile) {
      const baseIndex = Math.min(mobile.length - 1, Math.floor(abs));
      const nextIndex = Math.min(mobile.length - 1, baseIndex + 1);
      const fallbackPose: Pose = { x: 0, y: 0, rotate: 0, opacity: 1, z: 90, width: 88, height: 52 };
      const fromPose = mobile[baseIndex] ?? fallbackPose;
      const toPose = mobile[nextIndex] ?? fromPose;
      pose = mixPose(fromPose, toPose, abs - baseIndex);
      pose.x *= sign;
    } else if (abs <= 1) {
      pose = mixPose(desktop.center, desktop.near, abs);
    } else if (abs <= 2) {
      pose = mixPose(desktop.near, desktop.far, abs - 1);
    } else if (abs <= 3) {
      pose = mixPose(desktop.far, desktop.edge, abs - 2);
    } else if (abs <= 3.46) {
      pose = mixPose(desktop.edge, desktop.hidden, (abs - 3) / 0.46);
    } else {
      pose = desktop.hidden;
    }
    return pose;
  }

  function expandedHeroWidthVw(vw: number): number {
    const width = (cachedHeroFinalWidthPx / vw) * 100;
    return clamp(width, 1, 100);
  }

  function expandedHeroHeightSvh(metrics: HeroLayoutMetrics): number {
    return (cachedHeroFinalHeightPx / metrics.vh) * 100;
  }

  function expandedHeroContentScale(frame: HeroExpandedFrame, metrics: HeroLayoutMetrics): number {
    if (metrics.isMobile) return 1;
    const cardWidthPx = (metrics.vw * frame.width) / 100;
    const cardHeightPx = (metrics.vh * frame.height) / 100;
    const minScale = metrics.vw <= 900 ? 0.88 : metrics.vw <= 1100 ? 0.94 : 1;
    return clamp(Math.min(cardWidthPx / 1066, cardHeightPx / 666), minScale, 1.3);
  }

  function expandedHeroFrame(metrics: HeroLayoutMetrics): HeroExpandedFrame {
    const width = expandedHeroWidthVw(metrics.vw);
    const stageCenterY = metrics.stickyHeight / 2 + metrics.stageOffsetY;
    const height = expandedHeroHeightSvh(metrics);
    const finalY = cachedHeroFinalCardCenterY - stageCenterY;
    return {
      x: 0,
      y: finalY,
      width,
      height,
    };
  }

  function getHeroDragLayout(vw: number, isMobile: boolean): HeroDragLayout {
    const dragStep = isMobile ? Math.max(vw * 0.52, 220) : clamp(vw * 0.23, 290, 360);
    return {
      dragStep,
      releaseThreshold: dragStep * 0.38,
    };
  }

  function finishHeroEntrance(): void {
    heroEntranceProgress = 1;
    heroEntranceStartedAt = 0;
  }

  function updateHeroEntranceProgress(): boolean {
    if (heroEntranceProgress >= 1) return false;
    if (reduceMotionQuery.matches || window.scrollY > 8 || dragging) {
      finishHeroEntrance();
      return false;
    }

    const now = window.performance.now();
    if (heroEntranceStartedAt === 0) heroEntranceStartedAt = now;
    const rawProgress = clamp((now - heroEntranceStartedAt) / HERO_ENTRANCE_DURATION_MS, 0, 1);
    heroEntranceProgress = smooth(rawProgress);

    if (rawProgress >= 1) {
      finishHeroEntrance();
      return false;
    }

    return true;
  }

  function layoutCards(progress = renderedHeroProgress, options: { realtime?: boolean } = {}): void {
    const metrics = readHeroLayoutMetrics();
    const { isMobile, vw } = metrics;
    const expand = clamp(progress, 0, 1);
    const realtimeLayout = options.realtime ?? false;
    const isFinalFrame = expand >= HERO_FINAL_FRAME_LOCK_PROGRESS && !dragging;
    const activeScaleScrub = isFinalFrame
      ? 1
      : clamp((expand - HERO_ACTIVE_SCALE_START) / HERO_ACTIVE_SCALE_DURATION, 0, 1);
    const activeReveal = expand;
    const fadeSide = activeReveal;
    const dragLayout = getHeroDragLayout(vw, isMobile);
    const dragProgress = dragging ? dragDelta / dragLayout.dragStep : 0;
    const virtualCenterIndex = activeIndex - dragProgress;
    const centerPose = getHeroPose(0, metrics);
    const copyFade = activeReveal;
    const backgroundY = -cachedHeroBackgroundTravel * expand;
    const canNavigate = targetHeroProgress <= HERO_CARD_NAVIGATION_PROGRESS_LIMIT;
    const activeFrame = expandedHeroFrame(metrics);
    const activeContentScale = expandedHeroContentScale(activeFrame, metrics);

    heroEl.classList.toggle("is-scroll-driven", realtimeLayout && expand > 0.001 && !dragging);
    heroEl.style.setProperty("--hero-bottom-corner-opacity", String(smooth(clamp((expand - 0.84) / 0.16, 0, 1))));
    heroStageEl.style.setProperty("--stage-y", metrics.stageY);
    heroCardsEl.classList.toggle("is-drag-disabled", !canNavigate);
    heroCopyEl.style.setProperty("--hero-copy-opacity", String(1 - copyFade));
    heroCopyEl.style.setProperty("--hero-copy-y", backgroundY + "px");
    heroSloganEl.style.setProperty("--slogan-opacity", "1");
    heroSloganEl.style.setProperty("--slogan-y", backgroundY + "px");

    cards.forEach((card, index) => {
      const baseOffset = cardOffset(index);
      const rawOffset = dragging ? circularCardOffset(index, virtualCenterIndex) : baseOffset;
      const pose = getHeroPose(rawOffset, metrics);
      const lockedPose = getHeroPose(baseOffset, metrics);
      const interactivePose = dragging ? pose : lockedPose;
      const committedActive = Math.abs(baseOffset) < 0.42;
      const visibleActive = Math.abs(rawOffset) < 0.42;
      const x = interactivePose.x;
      const y =
        committedActive && isFinalFrame
          ? activeFrame.y
          : committedActive
            ? lerp(interactivePose.y, activeFrame.y, activeScaleScrub)
            : interactivePose.y + backgroundY;
      const sideOpacity = clamp(interactivePose.opacity * (1 - fadeSide), 0, interactivePose.opacity);
      const opacity = visibleActive ? 1 : sideOpacity;
      const detailMediaProgress =
        committedActive && !dragging ? clamp((expand - HERO_DETAIL_MEDIA_START) / HERO_DETAIL_MEDIA_DURATION, 0, 1) : 0;
      const detailContentProgress =
        committedActive && !dragging
          ? isFinalFrame
            ? 1
            : clamp((expand - HERO_DETAIL_CONTENT_START) / HERO_DETAIL_CONTENT_DURATION, 0, 1)
          : 0;
      const shellOpacity =
        committedActive && !dragging
          ? 1 - clamp((expand - HERO_SHELL_REVEAL_START) / HERO_SHELL_REVEAL_DURATION, 0, 1)
          : 1;
      const detailOpacity = detailContentProgress;
      const visualWidth =
        committedActive && isFinalFrame
          ? activeFrame.width
          : committedActive
            ? lerp(centerPose.width, activeFrame.width, activeScaleScrub)
            : centerPose.width;
      const visualHeight =
        committedActive && isFinalFrame
          ? activeFrame.height
          : committedActive
            ? lerp(centerPose.height, activeFrame.height, activeScaleScrub)
            : centerPose.height;
      const detailLayoutProgress =
        committedActive && isFinalFrame
          ? 1
          : committedActive && !dragging
            ? smooth(clamp((expand - HERO_DETAIL_LAYOUT_MORPH_START) / HERO_DETAIL_LAYOUT_MORPH_DURATION, 0, 1))
            : 0;
      const baseWidth =
        committedActive && isFinalFrame
          ? activeFrame.width
          : committedActive && !dragging
            ? lerp(visualWidth, activeFrame.width, detailLayoutProgress)
            : centerPose.width;
      const baseHeight =
        committedActive && isFinalFrame
          ? activeFrame.height
          : committedActive && !dragging
            ? lerp(visualHeight, activeFrame.height, detailLayoutProgress)
            : centerPose.height;
      const minCardScale = isMobile ? 0.48 : 0.38;
      const sideScaleSource = isMobile
        ? interactivePose.width / centerPose.width
        : interactivePose.height / centerPose.height;
      const sideScale = clamp(sideScaleSource, minCardScale, 1.08);
      const activeScaleX = visualWidth / baseWidth;
      const activeScaleY = visualHeight / baseHeight;
      const scaleX = committedActive && !dragging ? activeScaleX : sideScale;
      const scaleY = committedActive && !dragging ? activeScaleY : sideScale;
      const canPlayEntrance = !dragging && progress < 0.035 && heroEntranceProgress < 1;
      const entranceDistance = Math.min(Math.abs(baseOffset), 3);
      const entranceStart = committedActive ? 0 : 0.1 + Math.max(0, entranceDistance - 1) * HERO_ENTRANCE_SIDE_STEP;
      const entranceWindow = committedActive ? HERO_ENTRANCE_CENTER_DURATION : HERO_ENTRANCE_SIDE_WINDOW;
      const entranceReveal = canPlayEntrance
        ? smooth(clamp((heroEntranceProgress - entranceStart) / entranceWindow, 0, 1))
        : 1;
      const entranceX = canPlayEntrance ? lerp(0, x, entranceReveal) : x;
      const entranceY = canPlayEntrance ? lerp(0, y, entranceReveal) : y;
      const entranceScaleX = canPlayEntrance
        ? lerp(scaleX * (committedActive ? 0.96 : 0.88), scaleX, entranceReveal)
        : scaleX;
      const entranceScaleY = canPlayEntrance
        ? lerp(scaleY * (committedActive ? 0.96 : 0.88), scaleY, entranceReveal)
        : scaleY;
      const entranceOpacity = canPlayEntrance ? opacity * entranceReveal : opacity;
      card.classList.toggle("is-active-card", committedActive);
      card.classList.toggle("is-detail-expanded", committedActive && !dragging && detailMediaProgress > 0.02);
      const visualDepthOffset = dragging ? baseOffset : rawOffset;
      card.dataset["depth"] = String(Math.min(3, Math.round(Math.abs(visualDepthOffset))));
      card.style.setProperty("--detail-opacity", String(detailOpacity));
      card.style.setProperty("--detail-media-opacity", String(detailMediaProgress));
      card.style.setProperty("--detail-media-scale", String(lerp(1.018, 1, detailMediaProgress)));
      card.style.setProperty("--detail-scrim-opacity", String(detailMediaProgress));
      card.style.setProperty("--detail-copy-opacity", String(detailContentProgress));
      card.style.setProperty("--detail-copy-y", lerp(24, 0, detailContentProgress) + "px");
      card.style.setProperty("--detail-board-opacity", String(detailContentProgress));
      card.style.setProperty("--detail-board-y", lerp(28, 0, detailContentProgress) + "px");
      card.style.setProperty("--detail-board-scale", String(lerp(0.985, 1, detailContentProgress)));
      card.style.setProperty("--detail-content-scale", String(activeContentScale));
      card.style.setProperty("--shell-opacity", String(shellOpacity));
      const cardWidth = baseWidth + "vw";
      const cardHeight = baseHeight + "svh";
      if (card.style.getPropertyValue("--card-w") !== cardWidth) card.style.setProperty("--card-w", cardWidth);
      if (card.style.getPropertyValue("--card-h") !== cardHeight) card.style.setProperty("--card-h", cardHeight);
      card.style.zIndex = String(Math.round(interactivePose.z + (!dragging && committedActive ? 24 : 0)));
      card.style.opacity = String(entranceOpacity);
      card.style.pointerEvents =
        Math.abs(dragging ? rawOffset : baseOffset) < 1.25 && expand < 0.5 ? "auto" : committedActive ? "auto" : "none";
      card.style.transform =
        "translate3d(calc(-50% + " +
        entranceX +
        "px), calc(-50% + " +
        entranceY +
        "px), 0) scale(" +
        entranceScaleX +
        ", " +
        entranceScaleY +
        ")";
    });
  }

  function keepHeroScrubbing(): void {
    heroEl.classList.add("is-scrubbing");
    window.clearTimeout(scrubTimer);
    scrubTimer = window.setTimeout(() => {
      if (!ticking) heroEl.classList.remove("is-scrubbing");
    }, HERO_SCROLL_SCRUB_IDLE_MS);
  }

  function updateAll(): void {
    const shouldScrubUpdate = nextUpdateShouldScrub;
    nextUpdateShouldScrub = true;
    const inHeroRange = shouldLayoutHero();
    const isHeroEntranceAnimating = updateHeroEntranceProgress();
    if (inHeroRange || isHeroEntranceAnimating) {
      lastHeroFinal = false;
      layoutCards(renderedHeroProgress, { realtime: shouldScrubUpdate || isHeroEntranceAnimating });
      if (shouldScrubUpdate || isHeroEntranceAnimating) {
        keepHeroScrubbing();
      } else {
        heroEl.classList.remove("is-scrubbing");
      }
    } else {
      if (!lastHeroFinal) {
        renderedHeroProgress = targetHeroProgress;
        layoutCards(renderedHeroProgress, { realtime: true });
        lastHeroFinal = true;
      }
      heroEl.classList.remove("is-scrubbing");
    }
    options.onNavUpdate?.({
      progress: heroProgress(),
      inHeroRange,
      skipSectionRead: inHeroRange,
    });
    if (isHeroEntranceAnimating) {
      animationFrame = window.requestAnimationFrame(updateAll);
      ticking = true;
      return;
    }
    ticking = false;
    animationFrame = 0;
  }

  function requestUpdate(options: { scrub?: boolean } = {}): void {
    const shouldScrub = options.scrub ?? true;
    nextUpdateShouldScrub = shouldScrub;
    const inHeroRange = shouldLayoutHero();
    if (inHeroRange && shouldScrub) {
      keepHeroScrubbing();
    } else if (!shouldScrub) {
      window.clearTimeout(scrubTimer);
      heroEl.classList.remove("is-scrubbing");
    }
    if (!ticking) {
      animationFrame = window.requestAnimationFrame(updateAll);
      ticking = true;
    }
  }

  function renderHeroScrollProgress(): void {
    targetHeroProgress = clamp(heroScrollState.progress / HERO_EXPANSION_COMPLETE_PROGRESS, 0, 1);
    renderedHeroProgress = targetHeroProgress;
    lastHeroFinal = false;
    layoutCards(renderedHeroProgress, { realtime: true });
    keepHeroScrubbing();
    options.onNavUpdate?.({
      progress: targetHeroProgress,
      inHeroRange: shouldLayoutHero(),
      skipSectionRead: true,
    });
  }

  function setupHeroScrollTrigger(): void {
    heroScrollTween?.kill();
    heroScrollTween = gsap.fromTo(
      heroScrollState,
      { progress: 0 },
      {
        progress: 1,
        ease: "none",
        onUpdate: renderHeroScrollProgress,
        scrollTrigger: {
          trigger: heroEl,
          start: "top top",
          end: () => `+=${Math.max(1, heroProgressRange * HERO_EXPANSION_COMPLETE_PROGRESS)}`,
          scrub: reduceMotionQuery.matches ? true : HERO_SCROLL_SCRUB_SMOOTHING,
          invalidateOnRefresh: true,
          onLeave: () => {
            heroScrollState.progress = 1;
            renderHeroScrollProgress();
          },
          onLeaveBack: () => {
            heroScrollState.progress = 0;
            renderHeroScrollProgress();
          },
        },
      }
    );
  }

  const handleHeroPointerDown = (event: PointerEvent) => {
    if (event.pointerType === "mouse" && event.button !== 0) return;
    if (event.target instanceof Element && event.target.closest("a, button")) return;
    if (!canNavigateHeroCards()) return;
    finishHeroEntrance();
    dragging = true;
    didDragHero = false;
    dragStartX = event.clientX;
    dragDelta = 0;
    heroCardsEl.classList.add("is-dragging");
    rootEl.classList.add("is-dragging");
    heroCardsEl.setPointerCapture(event.pointerId);
  };

  const handleHeroPointerMove = (event: PointerEvent) => {
    if (!dragging) return;
    const vw = window.innerWidth;
    const isMobile = vw < 720;
    const layout = getHeroDragLayout(vw, isMobile);
    const delta = event.clientX - dragStartX;
    dragDelta = delta;
    if (Math.abs(dragDelta) > 4) didDragHero = true;
    if (didDragHero) event.preventDefault();
    requestUpdate();
  };

  const finishDrag = (event: PointerEvent) => {
    if (!dragging) return;
    const vw = window.innerWidth;
    const isMobile = vw < 720;
    const layout = getHeroDragLayout(vw, isMobile);
    if (typeof event.clientX === "number") {
      dragDelta = event.clientX - dragStartX;
    }
    const dragSlides = -dragDelta / layout.dragStep;
    let targetShift = 0;
    if (Math.abs(dragDelta) > layout.releaseThreshold) {
      targetShift = Math.sign(dragSlides) * Math.max(1, Math.round(Math.abs(dragSlides)));
    }
    setActiveHeroIndex(activeIndex + targetShift + cards.length * 12);
    dragging = false;
    dragDelta = 0;
    heroCardsEl.classList.remove("is-dragging");
    rootEl.classList.remove("is-dragging");
    if (heroCardsEl.hasPointerCapture(event.pointerId)) {
      heroCardsEl.releasePointerCapture(event.pointerId);
    }
    requestUpdate({ scrub: false });
    window.setTimeout(() => {
      didDragHero = false;
    }, 80);
  };

  createHeroWheelGestureHandler();
  heroCardsEl.addEventListener("pointerdown", handleHeroPointerDown);
  heroCardsEl.addEventListener("pointermove", handleHeroPointerMove);
  heroCardsEl.addEventListener("pointerup", finishDrag);
  heroCardsEl.addEventListener("pointercancel", finishDrag);
  heroCardsEl.addEventListener("lostpointercapture", finishDrag);
  cleanupCallbacks.push(() => {
    heroCardsEl.removeEventListener("pointerdown", handleHeroPointerDown);
    heroCardsEl.removeEventListener("pointermove", handleHeroPointerMove);
    heroCardsEl.removeEventListener("pointerup", finishDrag);
    heroCardsEl.removeEventListener("pointercancel", finishDrag);
    heroCardsEl.removeEventListener("lostpointercapture", finishDrag);
  });

  const isEditableKeyboardTarget = (target: EventTarget | null): boolean =>
    target instanceof HTMLElement && Boolean(target.closest("input, textarea, select, [contenteditable='true']"));

  const handleKeydown = (event: KeyboardEvent) => {
    if (event.key !== "ArrowRight" && event.key !== "ArrowLeft") return;
    if (isEditableKeyboardTarget(event.target) || !canNavigateHeroCards()) return;

    event.preventDefault();
    event.stopImmediatePropagation();
    if (handledHeroKeyboardEvents.has(event)) return;
    handledHeroKeyboardEvents.add(event);

    const now = window.performance.now();
    if (dragging || event.repeat || pressedHeroNavKey || now - lastKeyNavAt < HERO_KEY_NAV_COOLDOWN_MS) return;

    finishHeroEntrance();
    pressedHeroNavKey = event.code || event.key;
    lastKeyNavAt = now;
    window.clearTimeout(keyNavUnlockTimer);
    keyNavUnlockTimer = window.setTimeout(() => {
      pressedHeroNavKey = null;
    }, HERO_KEY_STUCK_RELEASE_MS);

    setActiveHeroIndex(activeIndex + (event.key === "ArrowRight" ? 1 : -1) + cards.length);
    dragDelta = 0;
    requestUpdate({ scrub: false });
  };
  const handleKeyup = (event: KeyboardEvent) => {
    if (event.key !== "ArrowRight" && event.key !== "ArrowLeft") return;
    event.preventDefault();
    pressedHeroNavKey = null;
    window.clearTimeout(keyNavUnlockTimer);
  };
  const handleResize = () => {
    refreshHeroMetrics();
    setupHeroScrollTrigger();
    requestUpdate();
  };
  window.addEventListener("keydown", handleKeydown);
  window.addEventListener("keyup", handleKeyup);
  window.addEventListener("resize", handleResize);
  cleanupCallbacks.push(() => {
    window.removeEventListener("keydown", handleKeydown);
    window.removeEventListener("keyup", handleKeyup);
    window.removeEventListener("resize", handleResize);
    heroScrollTween?.kill();
    if (animationFrame) window.cancelAnimationFrame(animationFrame);
    window.clearTimeout(scrubTimer);
    window.clearTimeout(keyNavUnlockTimer);
  });

  refreshHeroMetrics();
  setupHeroScrollTrigger();
  targetHeroProgress = heroProgress();
  renderedHeroProgress = targetHeroProgress;
  heroScrollState.progress = renderedHeroProgress;
  updateAll();

  return () => {
    cleanupCallbacks.splice(0).forEach((cleanup) => cleanup());
  };
}
