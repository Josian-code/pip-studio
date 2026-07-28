package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 内容资产列表响应。
 */
@Value
@Builder
@Schema(name = "ContentItemListVO", description = "内容资产列表响应")
public class ContentItemListVO {

    @Schema(description = "内容资产列表")
    List<ContentItemVO> items;
}
