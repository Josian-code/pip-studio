package com.pip.studio.module.admin.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 字典数据响应。
 */
@Value
@Builder
@Schema(name = "DictDataVO", description = "字典数据响应")
public class DictDataVO {

    @Schema(description = "字典数据 ID")
    Long id;

    @Schema(description = "字典展示名称")
    String dictName;

    @Schema(description = "字典值")
    Integer dictValue;

    @Schema(description = "所属字典类型 ID")
    Long dictTypeId;
}
