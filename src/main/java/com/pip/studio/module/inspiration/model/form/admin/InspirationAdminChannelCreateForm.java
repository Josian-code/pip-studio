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

    private Long platformId;

    @Size(max = 128)
    @Pattern(regexp = "([a-z0-9][a-z0-9._:-]*)?")
    private String channelKey = "";

    @Size(max = 255)
    private String channelName = "";

    @Pattern(regexp = "rss|html")
    private String sourceMode = "rss";

    @Size(max = 4000)
    private String channelDescription = "";

    @NotBlank
    @Size(max = 32)
    private String sourceKind = "rss";

    @NotNull
    private Boolean hotlistEnabled = false;

    @NotNull
    private Boolean subscriptionEnabled = true;

    @NotBlank
    @Size(max = 32)
    private String recommendedInspirationType = "article";

    @NotBlank
    @Size(max = 32)
    private String entryType = "executable_channel";

    @NotNull
    private Boolean primaryHotlist = false;

    @NotBlank
    @Size(max = 32)
    private String collectPolicy = "on_follow";

    @NotBlank
    @Size(max = 32)
    private String collectMode = "rss";

    @NotBlank
    @Size(max = 128)
    private String adapterCode = "generic_rss";

    @NotNull
    private Boolean subscriptionCatalogVisible = false;

    @NotNull
    private Boolean followable = true;

    @NotBlank
    @Pattern(regexp = "candidate|active|paused")
    private String lifecycleStatus = "candidate";

    @NotBlank
    @Pattern(regexp = "allowed|review|restricted|blocked")
    private String complianceStatus = "review";

    @Size(max = 4096)
    private String sourceUrl = "";

    @Size(max = 2048)
    private String homeUrl = "";

    @Size(max = 32000)
    private String templateSchemaJson = "{}";

    @Size(max = 64000)
    private String configJson = "{}";

    @NotNull
    @Min(60)
    private Integer refreshIntervalSeconds = 1800;

    @NotNull
    @Min(0)
    private Integer priority = 100;

    @NotNull
    @DecimalMin("0.1000")
    @DecimalMax("1.0000")
    private BigDecimal heatWeight = BigDecimal.ONE;

    @NotNull
    private Integer sortWeight = 0;
}
