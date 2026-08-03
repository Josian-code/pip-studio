package com.pip.studio.module.inspiration.model.form.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * 资讯选题后台新增平台请求。
 */
@Data
@Schema(name = "InspirationAdminPlatformCreateForm", description = "资讯选题后台新增平台请求")
public class InspirationAdminPlatformCreateForm {

    @NotBlank
    @Size(max = 128)
    @Pattern(regexp = "[a-z0-9][a-z0-9._-]*")
    private String platformKey;

    @NotBlank
    @Size(max = 255)
    private String platformName;

    @NotBlank
    @Size(max = 32)
    private String platformType = "other";

    @NotBlank
    @Size(max = 32)
    private String region = "global";

    @NotBlank
    @Size(max = 32)
    private String language = "und";

    @NotBlank
    @Size(max = 64)
    private String timezone = "UTC";

    @Size(max = 2048)
    private String homeUrl = "";

    @Size(max = 2048)
    private String logoSourceUrl = "";

    @Size(max = 1024)
    private String logoStorageKey = "";

    @Size(max = 32)
    private List<@Size(max = 255) String> aliases = new ArrayList<>();

    @NotNull
    private Boolean catalogVisible = false;

    @NotBlank
    @Size(max = 32)
    private String lifecycleStatus = "active";

    @NotNull
    @DecimalMin("0.1000")
    @DecimalMax("10.0000")
    private BigDecimal heatWeight = BigDecimal.ONE;

    @NotNull
    private Integer sortWeight = 0;
}
