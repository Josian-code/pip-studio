package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;

/** 原采用请求的只读观察；未查到不证明原提交未在途。 */
public record CreativeInspirationAdoptionRecoveryVO(
        @Schema(description = "数据库已观察到原采用事务完成") boolean observed,
        @Schema(description = "已完成的草稿 ID，十进制字符串；未观察到时为空") String briefId) {
}
