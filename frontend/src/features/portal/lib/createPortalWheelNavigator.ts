import type { WheelEventState } from "wheel-gestures";

const PORTAL_WHEEL_HORIZONTAL_RATIO = 1.35;
const PORTAL_WHEEL_MIN_DELTA = 0.6;
const PORTAL_WHEEL_RELEASE_AFTER_NAV_MS = 120;
const PORTAL_WHEEL_RELEASE_GAP_MS = 48;
const PORTAL_WHEEL_RELEASE_DELTA_MAX = 1.2;
const PORTAL_WHEEL_RELEASE_LOW_FRAME_COUNT = 2;
const PORTAL_WHEEL_REARM_MIN_DELTA = 5.2;
const PORTAL_WHEEL_REARM_GROWTH = 3.2;
const PORTAL_WHEEL_REARM_EXTRA_DELTA = 5.8;

export type PortalWheelNavigatorOptions = {
  horizontalRatio?: number;
  minDelta?: number;
  releaseAfterNavigateMs?: number;
  releaseGapMs?: number;
  releaseDeltaMax?: number;
  releaseLowFrameCount?: number;
  rearmMinDelta?: number;
  rearmGrowth?: number;
  rearmExtraDelta?: number;
};

export type PortalWheelNavigator = {
  readNavigationDeltaX: (state: WheelEventState, now?: number) => number | null;
  reset: () => void;
};

/**
 * 判断 wheel stream 当前帧是否具备横向导航意图。
 */
export function isPortalHorizontalWheelGesture(
  state: WheelEventState,
  options: Pick<PortalWheelNavigatorOptions, "horizontalRatio" | "minDelta"> = {}
): boolean {
  const horizontalRatio = options.horizontalRatio ?? PORTAL_WHEEL_HORIZONTAL_RATIO;
  const minDelta = options.minDelta ?? PORTAL_WHEEL_MIN_DELTA;
  const [deltaX, deltaY] = state.axisDelta;
  const [movementX, movementY] = state.axisMovement;
  const frameX = Math.abs(deltaX);
  const frameY = Math.abs(deltaY);
  const movementAbsX = Math.abs(movementX);
  const movementAbsY = Math.abs(movementY);
  const frameIsHorizontal = frameX > frameY * horizontalRatio && frameX >= minDelta;
  const gestureIsHorizontal = movementAbsX > movementAbsY * horizontalRatio && movementAbsX >= minDelta;

  return frameIsHorizontal && gestureIsHorizontal;
}

/**
 * 识别触摸板横向导航手势：一次连续滑动只触发一次，松开后的新加速冲量才触发下一次。
 */
export function createPortalWheelNavigator(options: PortalWheelNavigatorOptions = {}): PortalWheelNavigator {
  const releaseAfterNavigateMs = options.releaseAfterNavigateMs ?? PORTAL_WHEEL_RELEASE_AFTER_NAV_MS;
  const releaseGapMs = options.releaseGapMs ?? PORTAL_WHEEL_RELEASE_GAP_MS;
  const releaseDeltaMax = options.releaseDeltaMax ?? PORTAL_WHEEL_RELEASE_DELTA_MAX;
  const releaseLowFrameCount = options.releaseLowFrameCount ?? PORTAL_WHEEL_RELEASE_LOW_FRAME_COUNT;
  const rearmMinDelta = options.rearmMinDelta ?? PORTAL_WHEEL_REARM_MIN_DELTA;
  const rearmGrowth = options.rearmGrowth ?? PORTAL_WHEEL_REARM_GROWTH;
  const rearmExtraDelta = options.rearmExtraDelta ?? PORTAL_WHEEL_REARM_EXTRA_DELTA;
  let gestureHasNavigated = false;
  let gestureCanRearm = false;
  let lastEventAt = 0;
  let lastNavigateAt = 0;
  let lowDeltaFrameCount = 0;
  let lowestAbsXAfterRelease = Number.POSITIVE_INFINITY;

  function reset(): void {
    gestureHasNavigated = false;
    gestureCanRearm = false;
    lastEventAt = 0;
    lastNavigateAt = 0;
    lowDeltaFrameCount = 0;
    lowestAbsXAfterRelease = Number.POSITIVE_INFINITY;
  }

  function markReleaseCandidate(absX: number): void {
    gestureCanRearm = true;
    lowestAbsXAfterRelease = Math.min(lowestAbsXAfterRelease, absX);
  }

  function updateReleaseState(absX: number, now: number): boolean {
    if (!gestureHasNavigated || lastNavigateAt === 0 || now - lastNavigateAt < releaseAfterNavigateMs) {
      return false;
    }

    const gapMs = lastEventAt > 0 ? now - lastEventAt : 0;
    if (absX <= releaseDeltaMax) {
      lowDeltaFrameCount += 1;
      if (lowDeltaFrameCount >= releaseLowFrameCount) {
        markReleaseCandidate(absX);
      }
      return false;
    }

    if (gapMs >= releaseGapMs) {
      markReleaseCandidate(releaseDeltaMax);
      return true;
    }

    return false;
  }

  function isRearmedImpulse(absX: number): boolean {
    if (!gestureHasNavigated || !gestureCanRearm) return false;

    const releaseFloor = Number.isFinite(lowestAbsXAfterRelease) ? lowestAbsXAfterRelease : releaseDeltaMax;
    return absX >= rearmMinDelta && absX >= Math.max(releaseFloor * rearmGrowth, releaseFloor + rearmExtraDelta);
  }

  function commitNavigation(now: number): void {
    gestureHasNavigated = true;
    gestureCanRearm = false;
    lastNavigateAt = now;
    lowDeltaFrameCount = 0;
    lowestAbsXAfterRelease = Number.POSITIVE_INFINITY;
  }

  function readNavigationDeltaX(state: WheelEventState, now = window.performance.now()): number | null {
    if (state.isEnding || state.isStart) {
      reset();
      if (state.isEnding) return null;
    }

    const [deltaX] = state.axisDelta;
    const absX = Math.abs(deltaX);
    const isHorizontalGesture = isPortalHorizontalWheelGesture(state, options);

    const didArmFromCurrentGap = updateReleaseState(absX, now);
    lastEventAt = now;

    if (!isHorizontalGesture) return null;
    if (didArmFromCurrentGap) return null;
    if (state.isMomentum && !isRearmedImpulse(absX)) return null;
    if (gestureHasNavigated && !isRearmedImpulse(absX)) return null;

    commitNavigation(now);
    return deltaX;
  }

  return {
    readNavigationDeltaX,
    reset,
  };
}
