package com.pip.studio.module.account.model.form;

import com.pip.studio.common.enums.SocialPlatformStatusEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 平台目录维护参数；开关为已查看原值，不能从元数据保存入口改变。 */
public record SocialPlatformSaveForm(
        @NotBlank @Pattern(regexp = "[a-z][a-z0-9_]{1,63}")
        @Schema(description = "真实平台唯一标识，创建后不可改名") String platformKey,
        @NotBlank @Size(max = 128) @Schema(description = "平台显示名称") String name,
        @NotNull @Schema(description = "现有目录原状态；新建必须 disabled") SocialPlatformStatusEnum status,
        @Schema(description = "是否允许新增账号记录") boolean allowAddAccount,
        @Schema(description = "是否允许准备，不代表已具备适配器") boolean allowPrepare,
        @Schema(description = "是否允许提交，不替代生效规则和最终确认") boolean allowSubmit,
        @Schema(description = "更新必填，新建为空") Long expectedVersion,
        @NotBlank @Size(max = 500) @Schema(description = "变更原因，不含秘密或私人内容") String reason,
        @Size(max = 2048) @Schema(description = "平台官网") String officialSite,
        @Size(max = 2048) @Schema(description = "官方开发文档地址") String documentationUrl,
        @Size(max = 128) @Schema(description = "服务区域") String serviceRegion,
        @Size(max = 2000) @Schema(description = "平台说明") String description,
        @Size(max = 2048)
        @Pattern(regexp = "^(https?://[^\\s]+|[a-zA-Z0-9][a-zA-Z0-9/_\\-.]{0,2047})$",
                message = "Logo 必须是 HTTPS/HTTP 地址或受控对象存储引用")
        @Schema(description = "Logo 地址或受控对象存储引用") String logoUrl,
        @Size(max = 500) @Schema(description = "停用原因") String disabledReason,
        @Pattern(regexp = "recordOnly|reuseAdapter|newChannel",
                message = "接入策略必须为 recordOnly、reuseAdapter 或 newChannel")
        @Schema(description = "新增平台接入策略；只影响安全初始阶段，不直接开放发布") String integrationStrategy
) {
    /** 兼容配置包和历史调用方；平台资料字段默认为空。 */
    public SocialPlatformSaveForm(String platformKey, String name,
            SocialPlatformStatusEnum status, boolean allowAddAccount, boolean allowPrepare,
            boolean allowSubmit, Long expectedVersion, String reason) {
        this(platformKey, name, status, allowAddAccount, allowPrepare, allowSubmit,
                expectedVersion, reason, null, null, null, null, null, null, null);
    }
}
