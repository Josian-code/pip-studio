package com.pip.studio.module.inspiration.model.form.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 资讯选题后台编辑渠道请求。
 */
@Data
@Schema(name = "InspirationAdminChannelUpdateForm", description = "资讯选题后台编辑渠道请求")
public class InspirationAdminChannelUpdateForm {

    @NotNull
    private Long channelId;

    @NotNull
    private Long version;

    private Long platformId;

    @NotBlank
    @Size(max = 255)
    private String channelName;

    @Size(max = 4000)
    private String channelDescription = "";

    @Size(max = 2048)
    private String iconSourceUrl;

    @Size(max = 1024)
    private String iconStorageKey;

    @NotBlank
    @Size(max = 32)
    private String sourceKind;

    @NotNull
    private Boolean hotlistEnabled;

    @NotNull
    private Boolean subscriptionEnabled;

    @NotBlank
    @Size(max = 32)
    private String recommendedInspirationType;

    @NotBlank
    @Size(max = 32)
    private String entryType;

    @NotNull
    private Boolean primaryHotlist;

    @Size(max = 32)
    private String regionOverride = "";

    @Size(max = 32)
    private String languageOverride = "";

    @Size(max = 64)
    private String timezoneOverride = "";

    @NotNull
    private Boolean hotlistCatalogVisible;

    @NotNull
    private Boolean subscriptionCatalogVisible;

    @NotNull
    private Boolean followable;

    @NotBlank
    @Size(max = 32)
    private String collectPolicy;

    @NotBlank
    @Size(max = 32)
    private String collectMode;

    @NotBlank
    @Size(max = 128)
    private String adapterCode;

    @NotBlank
    @Size(max = 32)
    private String authMode;

    @Size(max = 4096)
    private String sourceUrl;

    @Size(max = 2048)
    private String homeUrl = "";

    @Size(max = 32000)
    private String templateSchemaJson;

    @NotBlank
    @Size(max = 64)
    private String configSchemaVersion;

    @Size(max = 64000)
    private String configJson;

    /** 结构化表单生成的顶层 JSON Merge Patch；普通后台页面优先使用该字段。 */
    @Size(max = 32000)
    private String configPatchJson;

    @Size(max = 128)
    private String credentialProfileKey;

    @NotNull
    @Min(60)
    private Integer refreshIntervalSeconds;

    @NotNull
    @Min(0)
    private Integer priority;

    @NotBlank
    @Size(max = 32)
    private String lifecycleStatus;

    @NotBlank
    @Size(max = 32)
    private String complianceStatus;

    @NotNull
    private Boolean manualRequired;

    @NotBlank
    @Size(max = 255)
    private String manualRequiredReason;

    @NotNull
    @DecimalMin("0.1000")
    @DecimalMax("10.0000")
    private BigDecimal heatWeight;

    @NotNull
    private Integer sortWeight;

    @Size(max = 500)
    private String reason = "";

    @Size(max = 128)
    private String previewToken = "";
}
