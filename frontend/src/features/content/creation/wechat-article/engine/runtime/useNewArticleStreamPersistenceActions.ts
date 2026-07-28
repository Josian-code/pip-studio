import { useArticleContentExport, usePreviewDownloadDocument } from "./useArticleExportRuntime";
import type { ArticleContentExportOptions, PreviewDownloadDocumentOptions } from "./useArticleExportRuntime";
import { usePreviewInlineAutoSave } from "./usePreviewInlineRuntime";
import type { PreviewInlineAutoSaveOptions } from "./usePreviewInlineAutoSave";
import { useStreamDraftPersistence } from "./useStreamDraftPersistence";
import type { StreamDraftPersistenceOptions } from "./useStreamDraftPersistence";
import { useStreamDocumentState } from "./useStreamUiRuntime";
import type { StreamDocumentStateOptions } from "./useStreamUiRuntime";
import { usePreviewWorkbenchGlobalEvents, usePreviewWorkbenchShortcuts } from "./usePreviewWorkbenchRuntime";
import type {
  PreviewWorkbenchGlobalEventsOptions,
  PreviewWorkbenchShortcutOptions,
} from "./usePreviewWorkbenchRuntime";

type RefLike<T = unknown> = {
  value: T;
};
type StreamPersistenceBridgeStream = NonNullable<StreamDraftPersistenceOptions["stream"]> &
  NonNullable<StreamDocumentStateOptions["stream"]> &
  NonNullable<ArticleContentExportOptions["stream"]> &
  NonNullable<PreviewInlineAutoSaveOptions["stream"]> &
  NonNullable<PreviewWorkbenchShortcutOptions["stream"]> & {
    articleTitle?: string | undefined;
  };
type StreamPersistenceBridgeForm = {
  sourceType?: unknown | undefined;
  templateKey?: unknown | undefined;
  templateKind?: unknown | undefined;
  templateLabel?: unknown | undefined;
  themeName?: unknown | undefined;
};

type TemplatePackLike =
  NonNullable<PreviewDownloadDocumentOptions["getTemplatePack"]> extends () => infer T
    ? Exclude<T, null | undefined>
    : never;

type StreamPersistenceBridgeOptions = Omit<StreamDraftPersistenceOptions, "form"> &
  PreviewWorkbenchShortcutOptions &
  PreviewWorkbenchGlobalEventsOptions &
  Pick<ArticleContentExportOptions, "getPreviewDocument" | "getPreviewWindow" | "hasActiveInlineEdit" | "notify"> &
  Pick<PreviewDownloadDocumentOptions, "getTableHeaderBackground"> & {
    commitInlinePreviewEdit?: (() => void) | undefined;
    currentTemplateDisplayPack: RefLike;
    deleteCurrentPreviewSourceBlock?: (() => unknown) | undefined;
    form?: StreamPersistenceBridgeForm | undefined;
    isHtmlStreamMode: RefLike<boolean>;
    isManualDraft?: PreviewInlineAutoSaveOptions["isManualDraft"] | undefined;
    stream: StreamPersistenceBridgeStream;
    streamSaving: RefLike<boolean>;
  };

export function useNewArticleStreamPersistenceActions(options: StreamPersistenceBridgeOptions) {
  const {
    commitInlinePreviewEdit,
    currentTemplateDisplayPack,
    deleteCurrentPreviewSourceBlock,
    form,
    getActiveBlockIndex,
    getInlineEditNode,
    getPreviewDocument,
    getPreviewWindow,
    handleAccountSwitched,
    handleWorkbenchShortcut,
    hasActiveInlineEdit,
    hasRedo,
    hasUndo,
    isHtmlStreamMode,
    isInlineEditEnabled,
    isManualDraft,
    isStreamEditorReady,
    navigateToPublish,
    normalizeHtmlSource,
    notify,
    publishingFromStream,
    runRedo,
    runUndo,
    selectedTemplateOption,
    shouldShowStream,
    stream,
    streamSaving,
    syncNewArticleRoute,
    clearPreviewSelectionFromOutside,
    clearTemplateAssetDragState,
    getTableHeaderBackground,
    hasMeaningfulContent,
  } = options;

  const streamDocumentState = useStreamDocumentState({ stream });
  const { streamDisplayTitle, streamNeedsSync, streamWordCount } = streamDocumentState;
  const draftForm: StreamDraftPersistenceOptions["form"] = {
    get sourceType() {
      return form?.sourceType;
    },
    get templateKey() {
      return form?.templateKey;
    },
    get templateKind() {
      return form?.templateKind;
    },
    get templateLabel() {
      return form?.templateLabel;
    },
    get themeName() {
      return form?.themeName;
    },
  };

  const isTemplatePackLike = (value: unknown): value is TemplatePackLike =>
    Boolean(value && typeof value === "object" && "html" in value);

  const previewDownloadDocument = usePreviewDownloadDocument({
    getTemplatePack: () => {
      const pack = currentTemplateDisplayPack.value;
      return isTemplatePackLike(pack) ? pack : null;
    },
    getTitle: () => streamDisplayTitle.value || stream.articleTitle || "公众号文章",
    isHtmlStreamMode: () => isHtmlStreamMode.value,
    getTableHeaderBackground,
  });
  const fallbackHtmlDownloadDocument = previewDownloadDocument.fallbackHtmlDocument;

  const articleContentExport = useArticleContentExport({
    stream,
    getPreviewDocument,
    getPreviewWindow,
    hasActiveInlineEdit,
    commitInlineEdit: commitInlinePreviewEdit,
    getDisplayTitle: () => streamDisplayTitle.value,
    getFallbackHtmlDocument: fallbackHtmlDownloadDocument,
    notify,
  });
  const copyStreamArticleContent = articleContentExport.copyArticleContent;
  const downloadStreamArticleContent = articleContentExport.downloadArticleContent;

  const { goToPublishFromStream, saveStreamDraft } = useStreamDraftPersistence({
    stream,
    form: draftForm,
    streamSaving,
    publishingFromStream,
    streamNeedsSync,
    selectedTemplateOption,
    getTitle: () => streamDisplayTitle.value,
    normalizeHtmlSource,
    hasMeaningfulContent,
    syncNewArticleRoute,
    navigateToPublish,
    notify,
  });

  const previewWorkbenchShortcuts = usePreviewWorkbenchShortcuts({
    stream,
    notify: notify || {},
    getInlineEditNode,
    getActiveBlockIndex,
    isInlineEditEnabled,
    isStreamEditorReady,
    shouldShowStream,
    hasUndo,
    hasRedo,
    commitInlinePreviewEdit,
    saveDraft: () => saveStreamDraft(),
    runUndo,
    runRedo,
    deleteCurrentBlock: deleteCurrentPreviewSourceBlock,
  });

  const previewWorkbenchGlobalEvents = usePreviewWorkbenchGlobalEvents({
    clearTemplateAssetDragState,
    handleAccountSwitched,
    handleWorkbenchShortcut,
    clearPreviewSelectionFromOutside,
  });

  const previewInlineAutoSave = usePreviewInlineAutoSave({
    stream,
    isSaving: () => streamSaving.value,
    isManualDraft,
    needsSync: () => streamNeedsSync.value,
    saveDraft: (saveOptions) => saveStreamDraft(saveOptions),
  });

  return {
    copyStreamArticleContent,
    downloadStreamArticleContent,
    fallbackHtmlDownloadDocument,
    goToPublishFromStream,
    previewInlineAutoSave,
    previewWorkbenchGlobalEvents,
    previewWorkbenchShortcuts,
    saveStreamDraft,
    streamDisplayTitle,
    streamDocumentState,
    streamNeedsSync,
    streamWordCount,
  };
}
