package com.pip.studio.module.content.model.vo;

import com.pip.studio.module.content.model.dto.CreativeLegacySourceAdoptionDTO;
import io.swagger.v3.oas.annotations.media.Schema;

/** 原子写入回执；用户仍需审阅来源读取结果，再明确采用来源快照。 */
public record CreativeLegacySourceAdoptionVO(
        @Schema(description = "已创建或原键找回的草稿") CreativeBriefSnapshotVO brief,
        @Schema(description = "原来源读取任务，可按任务状态继续审阅") CreativeSourceResolutionVO sourceResolution) {
    /** 只暴露业务定位，不暴露任务内部输入。 */
    public static CreativeLegacySourceAdoptionVO from(CreativeLegacySourceAdoptionDTO value) {
        return new CreativeLegacySourceAdoptionVO(CreativeBriefSnapshotVO.from(value.brief()),
                CreativeSourceResolutionVO.from(value.sourceResolution()));
    }
}
