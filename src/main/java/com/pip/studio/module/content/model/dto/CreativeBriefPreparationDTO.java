package com.pip.studio.module.content.model.dto;

/** 本地生成输入及摘要，不是已入库版本、费用确认或可执行 Job。 */
public record CreativeBriefPreparationDTO(CreativeFrozenInputDTO input, String inputHash) {
    @Override
    public String toString() {
        return "CreativeBriefPreparationDTO[inputHash=" + inputHash + "]";
    }
}
