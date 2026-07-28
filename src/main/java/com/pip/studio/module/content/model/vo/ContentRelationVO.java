package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 内容关系响应。
 */
@Value
@Builder
@Schema(name = "ContentRelationVO", description = "内容关系响应")
public class ContentRelationVO {

    @Schema(description = "内容关系 ID")
    Long relationId;

    @Schema(description = "工作空间 ID")
    Long workspaceId;

    @Schema(description = "源内容资产 ID")
    Long sourceContentItemId;

    @Schema(description = "目标内容资产 ID")
    Long targetContentItemId;

    @Schema(description = "关系类型")
    String relationType;

    @Schema(description = "关系 JSON")
    String relationJson;

    @Schema(description = "状态")
    String status;

    @Schema(description = "扩展元数据 JSON")
    String metaJson;

    @Schema(description = "创建时间")
    LocalDateTime createTime;

    @Schema(description = "更新时间")
    LocalDateTime updateTime;
}
