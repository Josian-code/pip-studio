package com.pip.studio.module.account.model.form;

import com.pip.studio.module.account.model.dto.AccountProfileSpecDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;

/** 管理员维护资料及创作偏好；不接收空间、平台、授权或凭据变更。 */
public record PlatformAccountAdminRecordSaveForm(
        @NotNull @Positive Long workspaceId,
        @NotNull @Positive Long accountId,
        @NotNull @PositiveOrZero Long expectedVersion,
        @NotBlank @Size(max = 255) String name,
        @Size(max = 128) String authorName,
        @Size(max = 2048) @Schema(description = "省略/null 保留头像，空字符串清除") String avatarUrl,
        @Valid @Schema(description = "省略保留画像；完整保存画像与创作默认") Preferences preferences) {
    public record Preferences(
            @NotNull @Positive Integer expectedIdentityVersion,
            @NotNull @PositiveOrZero Integer expectedProfileVersion,
            @NotNull @Valid AccountProfileSpecDTO profile,
            @Size(max = 4) List<@NotBlank String> preferredContentTypes) { }
}
