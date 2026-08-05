package com.pip.studio.module.inspiration.model.form.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * 资讯选题后台运行总览查询。
 */
@Data
@Schema(name = "InspirationAdminOverviewForm", description = "资讯选题后台运行总览查询")
public class InspirationAdminOverviewForm {

    @Pattern(regexp = "24h|7d")
    private String range = "24h";

    @Pattern(regexp = "all|hotlist|subscription")
    private String scope = "all";
}
