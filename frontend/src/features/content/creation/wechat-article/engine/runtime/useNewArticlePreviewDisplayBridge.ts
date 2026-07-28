import type { WatchSource } from "vue";
import { type StreamPreviewDisplayStateOptions, useStreamPreviewDisplayState } from "./useStreamUiRuntime";
import { type TemplateAssetLibraryOptions, useTemplateAssetLibrary } from "./useTemplateAssetRuntime";

type PreviewSrcdocSyncOptions = {
  shouldSkip?: (() => unknown) | undefined;
};

type NewArticlePreviewDisplayBridgeOptions = StreamPreviewDisplayStateOptions &
  TemplateAssetLibraryOptions & {
    bindPreviewSrcdocSync: (srcdoc: WatchSource<unknown>, options?: PreviewSrcdocSyncOptions) => unknown;
    previewOnlyWorkbench?: boolean | undefined;
  };

export function useNewArticlePreviewDisplayBridge(options: NewArticlePreviewDisplayBridgeOptions) {
  const { bindPreviewSrcdocSync, form, isEditingDraft, previewOnlyWorkbench, selectedTemplateOption, stream } = options;
  const streamPreviewDisplayState = useStreamPreviewDisplayState({
    stream,
    form,
    isEditingDraft,
    previewOnlyWorkbench,
  });
  const {
    blankPreviewDoc,
    isHtmlStreamMode,
    previewInlineEditEnabled,
    previewToolbarVisible,
    showStream,
    streamEditorMaskVisible,
    streamEditorReady,
    streamPreviewSrcdoc,
    streamWaitingFirstToken,
    useComposedTemplatePreview,
  } = streamPreviewDisplayState;
  bindPreviewSrcdocSync(streamPreviewSrcdoc, {
    shouldSkip: () => Boolean(stream?.active && isHtmlStreamMode.value),
  });

  const templateAssetLibrary = useTemplateAssetLibrary({
    form,
    selectedTemplateOption,
    isHtmlStreamMode,
    showStream,
  });
  const {
    currentTemplateAssetError,
    currentTemplateAssetLoading,
    currentTemplateDisplayPack,
    ensureTemplateAssetPack,
    showTemplateAssetPalette,
    templateAssetPaletteHint,
  } = templateAssetLibrary;

  return {
    blankPreviewDoc,
    currentTemplateAssetError,
    currentTemplateAssetLoading,
    currentTemplateDisplayPack,
    ensureTemplateAssetPack,
    isHtmlStreamMode,
    previewInlineEditEnabled,
    previewToolbarVisible,
    showStream,
    showTemplateAssetPalette,
    streamEditorMaskVisible,
    streamEditorReady,
    streamPreviewDisplayState,
    streamPreviewSrcdoc,
    streamWaitingFirstToken,
    templateAssetLibrary,
    templateAssetPaletteHint,
    useComposedTemplatePreview,
  };
}
