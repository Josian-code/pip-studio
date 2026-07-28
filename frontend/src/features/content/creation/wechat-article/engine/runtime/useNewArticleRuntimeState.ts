import { ref } from "vue";

import { useWriterPreviewUiState } from "./useStreamUiRuntime";
import type { RichEditorExpose, UploadListItem } from "../../types/articleWriterViewTypes";

export function useNewArticleRuntimeState() {
  return {
    loading: ref(true),
    submitting: ref(false),
    creatingBlankDraft: ref(false),
    accountSwitching: ref(false),
    streamSaving: ref(false),
    qualityChecking: ref(false),
    postReduceQualityRefreshing: ref(false),
    humanizingDraft: ref(false),
    aiTasteMode: ref("deep"),
    aiReduceTier: ref("standard"),
    publishingFromStream: ref(false),
    fileList: ref<UploadListItem[]>([]),
    streamEditorRef: ref<RichEditorExpose | null>(null),
    streamEditorRenderVersion: ref(0),
    previewFrame: ref<HTMLIFrameElement | null>(null),
    qualityOverlayEnabled: ref(false),
    writerPreviewUiState: useWriterPreviewUiState(),
  };
}
