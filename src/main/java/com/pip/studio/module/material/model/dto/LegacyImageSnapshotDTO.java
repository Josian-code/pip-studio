package com.pip.studio.module.material.model.dto;

/** 历史图片的受控归档定位；assetId 可空，定位摘要不代表旧对象字节不可变；无对象 Key/Prompt/URL。 */
public record LegacyImageSnapshotDTO(Long assetId, String sourceHash, String fileName) {
}
