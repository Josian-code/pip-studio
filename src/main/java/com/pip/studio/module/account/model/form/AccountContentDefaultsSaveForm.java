package com.pip.studio.module.account.model.form;

import com.pip.studio.module.account.model.dto.AccountContentDefaultsDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

/** 局部保存创作默认；画像、身份及连接不随本次保存重写。 */
public record AccountContentDefaultsSaveForm(
        @NotNull @Positive @Schema(description = "明确空间 ID") Long workspaceId,
        @NotNull @Positive @Schema(description = "明确账号 ID") Long accountId,
        @NotNull @Positive @Schema(description = "打开编辑时的身份业务版本") Integer expectedIdentityVersion,
        @NotNull @PositiveOrZero @Schema(description = "打开编辑时的画像业务版本，无画像为 0") Integer expectedProfileVersion,
        @NotNull @Positive @Schema(description = "创作默认格式，必须为画像格式 3") Integer schemaVersion,
        @Valid @Schema(description = "四种形式的默认参数；null 明确清除默认") AccountContentDefaultsDTO contentDefaults,
        @Schema(description = "用户明确采用旧微信默认时为 true；不隐式迁移") Boolean migrateSceneDefaults,
        @PositiveOrZero @Schema(description = "明确采用时看到的旧场景偏好版本；无记录为 null，bigint 可用十进制字符串传入")
        Long expectedScenePreferenceVersion,
        @Schema(description = "明确修改常用类型时为 true；省略保持已有选择") Boolean updatePreferredContentTypes,
        @jakarta.validation.constraints.Size(max = 4)
        @Schema(description = "常用类型原值；null 继承平台，空数组无偏好") java.util.List<String> preferredContentTypes) {
    /** 旧默认保存不覆盖另一配置区域。 */
    public AccountContentDefaultsSaveForm(Long workspaceId, Long accountId, Integer expectedIdentityVersion,
            Integer expectedProfileVersion, Integer schemaVersion, AccountContentDefaultsDTO contentDefaults,
            Boolean migrateSceneDefaults, Long expectedScenePreferenceVersion) {
        this(workspaceId, accountId, expectedIdentityVersion, expectedProfileVersion, schemaVersion,
                contentDefaults, migrateSceneDefaults, expectedScenePreferenceVersion, null, null);
    }
    /** 没有迁移意图的独立保存，保持旧调用方不读取场景偏好。 */
    public AccountContentDefaultsSaveForm(Long workspaceId, Long accountId, Integer expectedIdentityVersion,
            Integer expectedProfileVersion, Integer schemaVersion, AccountContentDefaultsDTO contentDefaults) {
        this(workspaceId, accountId, expectedIdentityVersion, expectedProfileVersion, schemaVersion, contentDefaults,
                null, null, null, null);
    }
}
