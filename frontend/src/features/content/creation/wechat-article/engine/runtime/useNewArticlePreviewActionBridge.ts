export type PreviewAction = {
  bivarianceHack(...args: unknown[]): unknown;
}["bivarianceHack"];
export type PreviewActionRef = Record<string, PreviewAction | undefined> | null;

export type PreviewActionBridge = {
  blockFormattingActions: PreviewActionRef;
  generatedImageSourceActions: PreviewActionRef;
  htmlInsertionActions: PreviewActionRef;
  imageInsertionActions: PreviewActionRef;
  inlineEditingActions: PreviewActionRef;
  inlineFormattingActions: PreviewActionRef;
  inlineImageCaptionActions: PreviewActionRef;
  inlineSelectionActions: PreviewActionRef;
  interactionBinder: PreviewActionRef;
  quoteFormattingActions: PreviewActionRef;
  tableFormattingActions: PreviewActionRef;
  textStyleActions: PreviewActionRef;
  toolbarCommandActions: PreviewActionRef;
};

export function useNewArticlePreviewActionBridge(): PreviewActionBridge {
  let inlineEditingActions: PreviewActionRef = null;
  let inlineSelectionActions: PreviewActionRef = null;
  let toolbarCommandActions: PreviewActionRef = null;
  let interactionBinder: PreviewActionRef = null;
  let imageInsertionActions: PreviewActionRef = null;
  let htmlInsertionActions: PreviewActionRef = null;
  let inlineImageCaptionActions: PreviewActionRef = null;
  let tableFormattingActions: PreviewActionRef = null;
  let textStyleActions: PreviewActionRef = null;
  let quoteFormattingActions: PreviewActionRef = null;
  let blockFormattingActions: PreviewActionRef = null;
  let inlineFormattingActions: PreviewActionRef = null;
  let generatedImageSourceActions: PreviewActionRef = null;

  return {
    get blockFormattingActions() {
      return blockFormattingActions;
    },
    set blockFormattingActions(value: PreviewActionRef) {
      blockFormattingActions = value;
    },
    get generatedImageSourceActions() {
      return generatedImageSourceActions;
    },
    set generatedImageSourceActions(value: PreviewActionRef) {
      generatedImageSourceActions = value;
    },
    get htmlInsertionActions() {
      return htmlInsertionActions;
    },
    set htmlInsertionActions(value: PreviewActionRef) {
      htmlInsertionActions = value;
    },
    get imageInsertionActions() {
      return imageInsertionActions;
    },
    set imageInsertionActions(value: PreviewActionRef) {
      imageInsertionActions = value;
    },
    get inlineEditingActions() {
      return inlineEditingActions;
    },
    set inlineEditingActions(value: PreviewActionRef) {
      inlineEditingActions = value;
    },
    get inlineFormattingActions() {
      return inlineFormattingActions;
    },
    set inlineFormattingActions(value: PreviewActionRef) {
      inlineFormattingActions = value;
    },
    get inlineImageCaptionActions() {
      return inlineImageCaptionActions;
    },
    set inlineImageCaptionActions(value: PreviewActionRef) {
      inlineImageCaptionActions = value;
    },
    get inlineSelectionActions() {
      return inlineSelectionActions;
    },
    set inlineSelectionActions(value: PreviewActionRef) {
      inlineSelectionActions = value;
    },
    get interactionBinder() {
      return interactionBinder;
    },
    set interactionBinder(value: PreviewActionRef) {
      interactionBinder = value;
    },
    get quoteFormattingActions() {
      return quoteFormattingActions;
    },
    set quoteFormattingActions(value: PreviewActionRef) {
      quoteFormattingActions = value;
    },
    get tableFormattingActions() {
      return tableFormattingActions;
    },
    set tableFormattingActions(value: PreviewActionRef) {
      tableFormattingActions = value;
    },
    get textStyleActions() {
      return textStyleActions;
    },
    set textStyleActions(value: PreviewActionRef) {
      textStyleActions = value;
    },
    get toolbarCommandActions() {
      return toolbarCommandActions;
    },
    set toolbarCommandActions(value: PreviewActionRef) {
      toolbarCommandActions = value;
    },
  };
}
