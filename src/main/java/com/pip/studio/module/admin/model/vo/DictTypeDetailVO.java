package com.pip.studio.module.admin.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 字典类型详情响应。
 */
@Value
@Builder
@Schema(name = "DictTypeDetailVO", description = "字典类型详情响应")
public class DictTypeDetailVO {

    @Schema(description = "字典类型 ID")
    Long id;

    @Schema(description = "字典类型名称")
    String dictTypeName;

    @Schema(description = "字典类型英文编码")
    String dictTypeEnName;

    @Schema(description = "字典类型说明")
    String dictTypeDesc;

    @Schema(description = "字典数据列表")
    List<DictDataVO> dictDataList;
}
