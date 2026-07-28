package com.pip.studio.module.admin.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 灵感管理资讯选题基础配置回滚请求。
 */
@Data
@Schema(name = "AdminInspirationNewsConfigRollbackForm", description = "灵感管理资讯选题基础配置回滚请求")
public class AdminInspirationNewsConfigRollbackForm {

    @Schema(description = "回滚目标配置版本 ID")
    private Long targetProfileId;

    @Schema(description = "回滚原因")
    private String reason;
}
