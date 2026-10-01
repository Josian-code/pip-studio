package com.pip.studio.module.content.model.dto;

/** 作品Owner在原头/正文锁序下读回的精确双版本基线。 */
public record ContentImageEditBaselineDTO(Long workspaceId, Long itemVersion,
        ContentRevisionDTO base, ContentImageEditSelectionDTO selection) {
}
