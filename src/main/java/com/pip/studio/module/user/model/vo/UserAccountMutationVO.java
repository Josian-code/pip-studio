package com.pip.studio.module.user.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 我的账户操作响应。
 */
@Value
@Builder
@Schema(name = "UserAccountMutationVO", description = "我的账户操作响应")
public class UserAccountMutationVO {

    @Schema(description = "是否操作成功")
    Boolean ok;

    @Schema(description = "操作提示")
    String message;
}
