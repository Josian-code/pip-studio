package com.pip.studio.module.inspiration.model.form.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 资讯选题后台渠道结构化采集配置查询。
 */
@Data
@Schema(name = "InspirationAdminChannelConfigSchemaForm", description = "渠道结构化采集配置查询")
public class InspirationAdminChannelConfigSchemaForm {

    @Min(1)
    private Long channelId;

    @Size(max = 32)
    private String sourceKind = "";

    @Size(max = 32)
    private String collectMode = "";

    @Size(max = 32)
    private String entryType = "";
}
