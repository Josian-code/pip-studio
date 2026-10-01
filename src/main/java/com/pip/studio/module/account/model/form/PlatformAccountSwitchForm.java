package com.pip.studio.module.account.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 切换当前平台账号请求。
 */
@Data
@Schema(name = "PlatformAccountSwitchForm", description = "切换当前平台账号请求")
public class PlatformAccountSwitchForm {

    @Schema(description = "工作空间 ID，省略时解析已有默认空间")
    private Long workspaceId;

    @Schema(description = "平台账号 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long platformAccountId;
}
