package com.pip.studio.module.inspiration.model.form.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 资讯选题后台新增 System 候选渠道请求。
 */
@Data
@Schema(name = "InspirationAdminChannelCreateForm", description = "资讯选题后台新增 System 候选渠道请求")
public class InspirationAdminChannelCreateForm {

    @NotNull
    private Long platformId;

    @NotBlank
    @Size(max = 128)
    @Pattern(regexp = "[a-z0-9][a-z0-9._:-]*")
    private String channelKey;

    @NotBlank
    @Size(max = 255)
    private String channelName;

    @Size(max = 4000)
    private String channelDescription = "";

    @Size(max = 2048)
    private String iconSourceUrl = "";

    @Size(max = 1024)
    private String iconStorageKey = "";

    @NotBlank
    @Size(max = 32)
    private String sourceKind;

    @NotNull
    private Boolean hotlistEnabled = false;

    @NotNull
    private Boolean subscriptionEnabled = false;

    @NotBlank
    @Size(max = 32)
    private String recommendedInspirationType = "article";

    @NotBlank
    @Size(max = 32)
    private String entryType = "executable_channel";

    @NotNull
    private Boolean primaryHotlist = false;

    @Size(max = 32)
    private String regionOverride = "";

    @Size(max = 32)
    private String languageOverride = "";

    @Size(max = 64)
    private String timezoneOverride = "";

    @NotBlank
    @Size(max = 32)
    private String collectPolicy = "manual";

    @NotBlank
    @Size(max = 32)
    private String collectMode;

    @NotBlank
    @Size(max = 128)
    private String adapterCode;

    @NotBlank
    @Size(max = 32)
    private String authMode = "none";

    @Size(max = 4096)
    private String sourceUrl = "";

    @Size(max = 2048)
    private String homeUrl = "";

    @Size(max = 32000)
    private String templateSchemaJson = "{}";

    @NotBlank
    @Size(max = 64)
    private String configSchemaVersion = "inspiration-channel-v1";

    @Size(max = 64000)
    private String configJson = "{}";

    @NotBlank
    @Size(max = 128)
    private String credentialProfileKey = "none";

    @NotNull
    @Min(60)
    private Integer refreshIntervalSeconds = 1800;

    @NotNull
    @Min(0)
    private Integer priority = 100;

    @NotNull
    @DecimalMin("0.1000")
    @DecimalMax("10.0000")
    private BigDecimal heatWeight = BigDecimal.ONE;

    @NotNull
    private Integer sortWeight = 0;
}
