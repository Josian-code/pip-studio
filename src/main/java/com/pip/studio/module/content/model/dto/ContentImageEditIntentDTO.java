package com.pip.studio.module.content.model.dto;

/** 用户单图意图；空间与原稿均须由Owner核验，模型和价格不由调用者提供。 */
public record ContentImageEditIntentDTO(Long workspaceId, ContentImageEditSelectionDTO selection,
        String prompt, Integer widthPx, Integer heightPx, Boolean useSourceAsReference, String requestId) {
    @Override
    public String toString() {
        return "ContentImageEditIntentDTO[workspaceId=" + workspaceId + "]";
    }
}
