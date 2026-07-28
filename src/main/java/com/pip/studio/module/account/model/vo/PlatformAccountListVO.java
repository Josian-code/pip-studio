package com.pip.studio.module.account.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 平台账号列表响应。
 */
@Value
@Builder
@Schema(name = "PlatformAccountListVO", description = "平台账号列表响应")
public class PlatformAccountListVO {

    @Schema(description = "是否请求成功")
    Boolean ok;

    @Schema(description = "当前激活账号")
    PlatformAccountVO activeAccount;

    @Schema(description = "账号列表")
    List<PlatformAccountVO> accounts;
}
