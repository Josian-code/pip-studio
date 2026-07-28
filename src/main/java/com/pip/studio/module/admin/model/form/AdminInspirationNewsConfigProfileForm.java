package com.pip.studio.module.admin.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 灵感管理资讯选题基础配置草稿保存和影响预览请求。
 */
@Data
@Schema(name = "AdminInspirationNewsConfigProfileForm", description = "灵感管理资讯选题基础配置草稿保存和影响预览请求")
public class AdminInspirationNewsConfigProfileForm {

    @Schema(description = "配置版本 ID；编辑已有草稿时传入")
    private Long profileId;

    @Schema(description = "配置类型：heat、dedup、industry、collection、retention、quality")
    private String configType;

    @Schema(description = "配置版本号；为空时由系统生成")
    private String configVersion;

    @Schema(description = "配置标题")
    private String title;

    @Schema(description = "配置摘要")
    private String summary;

    @Schema(description = "配置 JSON，必须是 JSON 对象")
    private String configJson;

    @Schema(description = "变更原因")
    private String changeReason;
}
