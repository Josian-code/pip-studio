package com.pip.studio.module.inspiration.model.form.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 资讯选题后台平台列表查询。
 */
@Data
@Schema(name = "InspirationAdminPlatformListForm", description = "资讯选题后台平台列表查询")
public class InspirationAdminPlatformListForm {

    @Size(max = 128)
    private String platformKey = "";

    @Size(max = 16)
    private String accessRegion = "";

    private Boolean nsfw;

    @Size(max = 32)
    private String platformType = "";

    @Size(max = 32)
    private String catalogVisibility = "";

    @Size(max = 32)
    private String healthStatus = "";

    @Size(max = 255)
    private String keyword = "";

    @Min(1)
    @Max(100)
    private Integer limit = 10;

    @Min(0)
    private Integer offset = 0;
}
