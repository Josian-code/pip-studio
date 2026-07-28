package com.pip.studio.module.admin.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

/**
 * 管理后台热点行业人工修正请求。
 */
@Data
@Schema(name = "AdminHotspotIndustryCorrectionForm", description = "管理后台热点行业人工修正请求")
public class AdminHotspotIndustryCorrectionForm {

    @Schema(description = "修正后的行业 key 列表，最多保留前三个")
    private List<String> industryKeys;
}
