import { shallowRef } from "vue";

type PreviewCleanup = (() => void) | null;

function isPreviewElement(value: unknown): value is HTMLElement {
  return Boolean(value && typeof value === "object" && (value as { nodeType?: unknown }).nodeType === 1);
}

export function useNewArticlePreviewBridgeState() {
  let interactionCleanup: PreviewCleanup = null;
  let clickFocusTimer: number | null = null;
  let inlineEditNode: HTMLElement | null = null;
  let inlineEditCleanup: PreviewCleanup = null;
  let inlineOriginalHtml = "";
  let inlineOriginalOuterHtml = "";
  let inlineActiveCell: Element | null = null;

  const inlineEditingState = {
    outlineSource: shallowRef<(() => string) | null>(null),
    get activeCell() {
      return inlineActiveCell;
    },
    set activeCell(value: Element | null) {
      inlineActiveCell = value;
    },
    get cleanup() {
      return inlineEditCleanup;
    },
    set cleanup(value: PreviewCleanup) {
      inlineEditCleanup = value;
    },
    get node() {
      return inlineEditNode;
    },
    set node(value: Element | null) {
      inlineEditNode = isPreviewElement(value) ? value : null;
    },
    get originalHtml() {
      return inlineOriginalHtml;
    },
    set originalHtml(value: string) {
      inlineOriginalHtml = value;
    },
    get originalOuterHtml() {
      return inlineOriginalOuterHtml;
    },
    set originalOuterHtml(value: string) {
      inlineOriginalOuterHtml = value;
    },
  };

  const interactionBindingState = {
    get cleanup() {
      return interactionCleanup;
    },
    set cleanup(value: PreviewCleanup) {
      interactionCleanup = value;
    },
    get clickFocusTimer() {
      return clickFocusTimer;
    },
    set clickFocusTimer(value: number | null) {
      clickFocusTimer = value;
    },
  };

  return {
    get clickFocusTimer() {
      return clickFocusTimer;
    },
    set clickFocusTimer(value: number | null) {
      clickFocusTimer = value;
    },
    inlineEditingState,
    get inlineEditNode() {
      return inlineEditNode;
    },
    set inlineEditNode(value: HTMLElement | null) {
      inlineEditNode = isPreviewElement(value) ? value : null;
    },
    get inlineOriginalHtml() {
      return inlineOriginalHtml;
    },
    get inlineOriginalOuterHtml() {
      return inlineOriginalOuterHtml;
    },
    interactionBindingState,
    get interactionCleanup() {
      return interactionCleanup;
    },
    set interactionCleanup(value: PreviewCleanup) {
      interactionCleanup = value;
    },
  };
}
