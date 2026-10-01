package com.pip.studio.module.material.model.vo;

import com.pip.studio.module.material.model.dto.RegisteredImageSnapshotDTO;

/** 不返回原对象地址、元数据或 Prompt。 */
public record RegisteredImageSnapshotVO(String assetId, String workspaceId, String fileName,
                                        String sourceHash, ImmutableImageVO image) {
    public static RegisteredImageSnapshotVO from(RegisteredImageSnapshotDTO value) {
        return new RegisteredImageSnapshotVO(value.assetId().toString(), value.workspaceId().toString(),
                value.fileName(), value.sourceHash(), value.image() == null ? null : ImmutableImageVO.from(value.image()));
    }
}
