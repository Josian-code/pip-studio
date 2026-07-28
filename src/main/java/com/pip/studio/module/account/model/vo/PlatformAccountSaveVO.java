package com.pip.studio.module.account.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 平台账号保存响应。
 */
@Value
@Builder
@Schema(name = "PlatformAccountSaveVO", description = "平台账号保存响应")
public class PlatformAccountSaveVO {

    @Schema(description = "是否保存成功")
    Boolean ok;

    @Schema(description = "平台账号 ID")
    Long accountId;

    @Schema(description = "映射后的平台账号 ID")
    Long platformAccountId;
}
