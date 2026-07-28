import type { ArticleId } from "./articleCreationRuntimeTypes";

export interface StreamTypingCompleteEvent {
  [key: string]: unknown;
  _typedFinalReady?: boolean | undefined;
  articleId?: ArticleId | undefined;
  compositeScore?: unknown | undefined;
  content?: unknown | undefined;
  contentFormat?: string | undefined;
  contentPlan?: unknown | undefined;
  message?: string | undefined;
  qualityDistribution?: unknown | undefined;
  qualityHumanizer?: unknown | undefined;
  qualityLabel?: string | undefined;
  qualityParagraphs?: unknown | undefined;
  qualitySections?: unknown | undefined;
  stage?: string | undefined;
  status?: string | undefined;
  title?: string | undefined;
  type?: string | undefined;
}

type StreamTypingStream = {
  contentFormat?: string | undefined;
  markdown?: unknown | undefined;
  rawContent?: unknown | undefined;
};

type StreamTypingQueueOptions = {
  restart?: unknown | undefined;
};

type StreamTypingQueueConfig = {
  applyText?: ((content: unknown, format: string) => void) | undefined;
  defaultFormat?: (() => string) | undefined;
  onPendingComplete?: ((event: StreamTypingCompleteEvent) => void) | undefined;
  stream?: StreamTypingStream | null | undefined;
};

export function useStreamTypingQueue(options: StreamTypingQueueConfig = {}) {
  const stream = options.stream;
  const defaultFormat = options.defaultFormat || (() => stream?.contentFormat || "markdown");
  const applyText = options.applyText || (() => {});
  const onPendingComplete = options.onPendingComplete || (() => {});

  let queue = "";
  let timer = 0;
  let format = "markdown";
  let pendingCompleteEvent: StreamTypingCompleteEvent | null = null;
  let drainResolvers: Array<() => void> = [];

  function clearTimer() {
    if (timer) {
      window.clearTimeout(timer);
      timer = 0;
    }
  }

  function finishWaiters() {
    const resolvers = drainResolvers;
    drainResolvers = [];
    resolvers.forEach((resolve) => resolve());
  }

  function hasQueuedText() {
    return Boolean(queue);
  }

  function hasBuffered() {
    return Boolean(queue || timer);
  }

  function hasPending() {
    return Boolean(queue || timer || pendingCompleteEvent);
  }

  function nextToken(nextFormat = stream?.contentFormat || "markdown") {
    if (!queue) return "";
    const normalizedFormat = nextFormat || stream?.contentFormat || "markdown";
    if (normalizedFormat === "html") {
      if (queue.startsWith("<")) {
        const tagEnd = queue.indexOf(">");
        return tagEnd >= 0 ? queue.slice(0, tagEnd + 1) : "";
      }
      if (queue.startsWith("&")) {
        const entityEnd = queue.indexOf(";");
        if (entityEnd > 0 && entityEnd <= 12) {
          return queue.slice(0, entityEnd + 1);
        }
      }
    }
    return Array.from(queue)[0] || "";
  }

  function resolvePendingCompleteWhenIdle() {
    if (queue || timer || !pendingCompleteEvent) return false;
    const pendingComplete = pendingCompleteEvent;
    pendingCompleteEvent = null;
    onPendingComplete(pendingComplete);
    return true;
  }

  function drain() {
    if (!queue) {
      timer = 0;
      resolvePendingCompleteWhenIdle();
      if (!hasPending()) {
        finishWaiters();
      }
      return;
    }
    const activeFormat = format || stream?.contentFormat || "markdown";
    const nextChunk = nextToken(activeFormat);
    if (!nextChunk) {
      timer = window.setTimeout(drain, 16);
      return;
    }
    queue = queue.slice(nextChunk.length);
    applyText(`${stream?.rawContent || ""}${nextChunk}`, activeFormat);
    if (queue) {
      const nextDelay = activeFormat === "html" && nextChunk.startsWith("<") ? 0 : 12;
      timer = window.setTimeout(drain, nextDelay);
    } else {
      timer = 0;
      resolvePendingCompleteWhenIdle();
      if (!hasPending()) {
        finishWaiters();
      }
    }
  }

  function queueDelta(delta: unknown, nextFormat = stream?.contentFormat || "markdown") {
    const incomingDelta = String(delta || "");
    if (!incomingDelta) return;
    format = nextFormat || stream?.contentFormat || "markdown";
    queue += incomingDelta;
    if (!timer) {
      drain();
    }
  }

  function resetDisplay(nextFormat = stream?.contentFormat || "markdown") {
    if (!stream) return;
    stream.rawContent = "";
    stream.markdown = "";
    stream.contentFormat = nextFormat || "markdown";
    queue = "";
    format = stream.contentFormat;
  }

  function currentTarget() {
    return `${stream?.rawContent || ""}${queue || ""}`;
  }

  function queueContent(
    content: unknown,
    nextFormat = stream?.contentFormat || "markdown",
    queueOptions: StreamTypingQueueOptions = {}
  ) {
    const nextContent = String(content || "");
    const activeFormat = nextFormat || stream?.contentFormat || "markdown";
    if (!nextContent.trim()) {
      flushContent("", activeFormat);
      return;
    }

    const currentRaw = String(stream?.rawContent || "");
    const currentTargetValue = currentTarget();
    const currentFormat = format || stream?.contentFormat || "markdown";
    if (nextContent === currentRaw || nextContent === currentTargetValue) return;

    let delta: string;
    if (
      !queueOptions.restart &&
      activeFormat === currentFormat &&
      currentTargetValue &&
      nextContent.startsWith(currentTargetValue)
    ) {
      delta = nextContent.slice(currentTargetValue.length);
    } else if (
      !queueOptions.restart &&
      activeFormat === currentFormat &&
      currentRaw &&
      nextContent.startsWith(currentRaw)
    ) {
      clearTimer();
      queue = "";
      delta = nextContent.slice(currentRaw.length);
    } else if (!queueOptions.restart && !currentRaw && !String(stream?.markdown || "").trim() && !queue) {
      delta = nextContent;
    } else {
      clearTimer();
      resetDisplay(activeFormat);
      delta = nextContent;
    }

    if (!delta) {
      resolvePendingCompleteWhenIdle();
      return;
    }
    queueDelta(delta, activeFormat);
  }

  function flushContent(content: unknown, nextFormat = stream?.contentFormat || "markdown") {
    clearTimer();
    queue = "";
    format = nextFormat || stream?.contentFormat || "markdown";
    applyText(content, format);
    finishWaiters();
  }

  function flushPending() {
    clearTimer();
    const pending = queue;
    const pendingFormat = format || stream?.contentFormat || "markdown";
    queue = "";
    format = pendingFormat;
    if (pending) {
      applyText(`${stream?.rawContent || ""}${pending}`, pendingFormat);
    }
    if (pendingCompleteEvent) {
      const pendingComplete = pendingCompleteEvent;
      pendingCompleteEvent = null;
      onPendingComplete(pendingComplete);
    }
    finishWaiters();
  }

  function settle(content = "", nextFormat = stream?.contentFormat || "markdown") {
    clearTimer();
    queue = "";
    format = nextFormat || stream?.contentFormat || "markdown";
    if (String(content || "").trim()) {
      applyText(content, format);
    }
    finishWaiters();
  }

  function waitForFinish(timeoutMs = 180000) {
    if (!hasPending()) return Promise.resolve();
    return new Promise<void>((resolve) => {
      const timeout = window.setTimeout(() => {
        drainResolvers = drainResolvers.filter((item) => item !== done);
        resolve();
      }, timeoutMs);
      function done() {
        window.clearTimeout(timeout);
        resolve();
      }
      drainResolvers.push(done);
    });
  }

  function reset(nextFormat = defaultFormat()) {
    clearTimer();
    queue = "";
    format = nextFormat || stream?.contentFormat || "markdown";
    pendingCompleteEvent = null;
    finishWaiters();
  }

  function setPendingComplete(event: StreamTypingCompleteEvent | null | undefined) {
    pendingCompleteEvent = event || null;
  }

  function clearPendingComplete() {
    pendingCompleteEvent = null;
  }

  return {
    clearPendingComplete,
    currentTarget,
    finishWaiters,
    flushContent,
    flushPending,
    hasBuffered,
    hasPending,
    hasQueuedText,
    queueContent,
    queueDelta,
    reset,
    resetDisplay,
    resolvePendingCompleteWhenIdle,
    setPendingComplete,
    settle,
    waitForFinish,
  };
}
