package com.pip.studio.module.content.model.dto;

/** 已原子创建的 Brief 和来源读取定位；并不表示证据已读取或被用户采用。 */
public record CreativeLegacySourceAdoptionDTO(CreativeBriefSnapshotDTO brief,
        CreativeSourceResolutionDTO sourceResolution) {
}
