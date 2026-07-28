import { nextTick, watch } from "vue";

import { applyPreviewQualityMarks as applyPreviewQualityMarksToDocument } from "../../lib/previewQualityOverlay";
import type { PreviewQualityOverlayOptions } from "./streamQualityTypes";

export function usePreviewQualityOverlayActions(
  options: PreviewQualityOverlayOptions = {} as PreviewQualityOverlayOptions
) {
  const getPreviewDocument = options.getPreviewDocument || (() => null);
  const isEnabled = options.isEnabled || (() => false);
  const getMarks = options.getMarks || (() => []);
  const previewDocSource = options.previewDocSource || (() => null);

  function applyPreviewQualityMarks() {
    applyPreviewQualityMarksToDocument(getPreviewDocument(), {
      enabled: isEnabled(),
      marks: getMarks(),
    });
  }

  if (options.autoApply !== false) {
    watch(
      () => [isEnabled(), getMarks(), previewDocSource()],
      () => {
        nextTick(() => applyPreviewQualityMarks());
      },
      { deep: true, flush: "post" }
    );
  }

  return {
    applyPreviewQualityMarks,
  };
}
