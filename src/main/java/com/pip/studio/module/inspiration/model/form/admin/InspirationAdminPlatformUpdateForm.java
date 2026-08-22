package com.pip.studio.module.inspiration.model.form.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * 资讯选题后台编辑平台请求。
 */
@Data
@Schema(name = "InspirationAdminPlatformUpdateForm", description = "资讯选题后台编辑平台请求")
public class InspirationAdminPlatformUpdateForm {

    @NotBlank
    @Size(max = 128)
    private String platformKey;

    @NotNull
    private Long version;

    @NotBlank
    @Size(max = 255)
    private String platformName;

    @NotBlank
    @Size(max = 32)
    private String platformType;

    @NotBlank
    @Size(max = 32)
    private String defaultRegion;

    @NotBlank
    @Size(max = 32)
    private String defaultLanguage;

    @NotBlank
    @Size(max = 64)
    private String defaultTimezone;

    @Size(max = 2048)
    private String homeUrl = "";

    @Size(max = 2048)
    private String logoSourceUrl;

    @Size(max = 1024)
    private String logoStorageKey;

    @Size(max = 32)
    private List<@Size(max = 255) String> aliases = new ArrayList<>();

    @NotNull
    private Boolean catalogVisible;

    @NotBlank
    @Size(max = 32)
    private String lifecycleStatus;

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
