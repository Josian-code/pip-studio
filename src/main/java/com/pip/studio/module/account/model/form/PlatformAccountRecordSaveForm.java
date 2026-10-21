package com.pip.studio.module.account.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** 通用账号记录维护，不接收授权、scope、已验证身份或凭据。 */
public record PlatformAccountRecordSaveForm(
        @NotNull @Positive @Schema(description = "明确空间 ID") Long workspaceId,
        @Positive @Schema(description = "新建为空；更新必须提供本空间账号 ID") Long accountId,
        @PositiveOrZero @Schema(description = "更新必填的账号 CAS 版本，新建为空") Long expectedVersion,
        @NotBlank @Pattern(regexp = "[a-z][a-z0-9_]{0,63}")
        @Schema(description = "后台发布目录平台键，创建后不可更换") String platformKey,
        @NotBlank @Size(max = 255) @Schema(description = "账号名称") String name,
        @Size(max = 255) @Schema(description = "用户记录的外部账号身份，可空，不代表已授权") String externalAccountId,
        @Size(max = 128) @Schema(description = "默认署名，可空") String authorName,
        @Size(max = 2048) @Schema(description = "账号头像 http(s) 地址或受控同源图片路径；省略/null 保留，空字符串清除")
        String avatarUrl,
        @Size(max = 255) @Schema(description = "公开昵称；省略保持现值，空字符串清除") String displayName,
        @Size(max = 2048) @Schema(description = "公开主页 HTTPS/HTTP 地址；省略保持现值，空字符串清除") String accountUrl,
        @Pattern(regexp = "personal|page|channel|organization|business")
        @Schema(description = "目标类别；省略保持，具体支持依平台声明") String accountType
) {
    public PlatformAccountRecordSaveForm(Long workspaceId, Long accountId, Long expectedVersion,
            String platformKey, String name, String externalAccountId, String authorName, String avatarUrl) {
        this(workspaceId, accountId, expectedVersion, platformKey, name, externalAccountId, authorName,
                avatarUrl, null, null, null);
    }
    /** 既有普通资料调用省略头像时保持原元数据。 */
    public PlatformAccountRecordSaveForm(Long workspaceId, Long accountId, Long expectedVersion,
            String platformKey, String name, String externalAccountId, String authorName) {
        this(workspaceId, accountId, expectedVersion, platformKey, name, externalAccountId, authorName,
                null, null, null, null);
    }
}
