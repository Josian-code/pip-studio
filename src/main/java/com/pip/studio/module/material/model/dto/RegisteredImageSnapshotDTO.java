package com.pip.studio.module.material.model.dto;

/** 已登记原图的精确定位；不可变原件直接复用，旧原件须明确归档。 */
public record RegisteredImageSnapshotDTO(Long assetId, Long workspaceId, String fileName,
                                         String sourceHash, ImmutableImageRefDTO image) {
}
