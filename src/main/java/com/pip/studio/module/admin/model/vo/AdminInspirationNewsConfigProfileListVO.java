package com.pip.studio.module.admin.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 灵感管理资讯选题基础配置版本列表。
 */
@Value
@Builder
@Schema(name = "AdminInspirationNewsConfigProfileListVO", description = "灵感管理资讯选题基础配置版本列表")
public class AdminInspirationNewsConfigProfileListVO {

    @Schema(description = "配置版本列表")
    List<AdminInspirationNewsConfigProfileVO> items;

    @Schema(description = "总数")
    Integer total;

    @Schema(description = "已发布版本数量")
    Integer publishedCount;

    @Schema(description = "草稿数量")
    Integer draftCount;

    @Schema(description = "已归档版本数量")
    Integer archivedCount;
}
