package com.pip.studio.module.content.model.vo;

import com.pip.studio.module.content.model.dto.CreativeGenerationRequestDTO;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

/** 原生成引用的无损投影；不把 Java Long 转为浏览器浮点数。 */
public record CreativeGenerationRequestVO(
        @Schema(description = "原引用格式版本") int schemaVersion,
        @Schema(description = "原不可变输入版本 ID，十进制字符串") String briefVersionId,
        @Schema(description = "原完整输入 SHA-256") String inputHash,
        @Schema(description = "原作品 ID，十进制字符串") String contentItemId,
        @Schema(description = "准备生成时作品头 CAS，非当前头") String baseItemVersion,
        @Schema(description = "原工作行 ID，十进制字符串") String baseBodyId,
        @Schema(description = "原工作行 CAS，十进制字符串") String baseBodyVersion,
        @Schema(description = "原工作行 SHA-256") String baseBodyHash,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "单图新意图的父 Command ID，十进制字符串") String retryOfCommandId,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "待补齐的原冻结图片位置") String retryStepKey) {
    /** 投影原引用，不加载最新工作稿。 */
    public static CreativeGenerationRequestVO from(CreativeGenerationRequestDTO dto) {
        return new CreativeGenerationRequestVO(dto.schemaVersion(), dto.briefVersionId().toString(), dto.inputHash(),
                dto.contentItemId().toString(), dto.baseItemVersion().toString(), dto.baseBodyId().toString(),
                dto.baseBodyVersion().toString(), dto.baseBodyHash(),
                dto.retryOfCommandId() == null ? null : dto.retryOfCommandId().toString(), dto.retryStepKey());
    }
}
