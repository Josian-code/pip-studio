package com.pip.studio.module.inspiration.model.form.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 资讯选题后台平台详情查询。
 */
@Data
@Schema(name = "InspirationAdminPlatformDetailForm", description = "资讯选题后台平台详情查询")
public class InspirationAdminPlatformDetailForm {

    @NotBlank
    @Size(max = 128)
    private String platformKey;
}
