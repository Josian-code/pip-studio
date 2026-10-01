package com.pip.studio.module.content.model.vo;

import com.pip.studio.module.content.model.dto.CreativeBriefVersionDTO;
import io.swagger.v3.oas.annotations.media.Schema;

/** 冻结事实响应，历史头版本不能替代草稿详情的当前 CAS。 */
public record CreativeBriefVersionVO(
        @Schema(description = "不可变版本 ID，十进制字符串") String versionId,
        @Schema(description = "草稿内业务版本号，十进制字符串") String versionNo,
        @Schema(description = "首次冻结完成后的头 CAS；历史回读并不刷新此字段") String headVersionAfterFreeze,
        @Schema(description = "原输入的可展示投影，不含 Prompt 或秘密") CreativeBriefPreparationVO preparation) {
    /** 转换原版本，不消费最新默认或改变历史条件。 */
    public static CreativeBriefVersionVO from(CreativeBriefVersionDTO dto) {
        return new CreativeBriefVersionVO(dto.versionId().toString(), dto.versionNo().toString(),
                dto.headVersionAfterFreeze().toString(), CreativeBriefPreparationVO.from(dto.preparation()));
    }
}
