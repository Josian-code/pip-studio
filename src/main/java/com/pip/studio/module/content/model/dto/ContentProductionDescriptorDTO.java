package com.pip.studio.module.content.model.dto;

import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.CreationModelRoleEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Set;

/** 已部署生产实现的静态声明，不等于当前空间有模型或执行许可。 */
public record ContentProductionDescriptorDTO(
        @Schema(description = "稳定生产器键") String producerKey,
        @Schema(description = "精确契约版本") int contractVersion,
        @Schema(description = "产物形式") CreationContentTypeEnum contentType,
        @Schema(description = "真实支持的表现子型") Set<String> presentationSubtypes,
        @Schema(description = "选择策略时空子型的默认值，不写回旧输入") String defaultSubtype,
        @Schema(description = "报价和模型选择的实际角色") CreationModelRoleEnum modelRole) {
    public ContentProductionDescriptorDTO { presentationSubtypes = Set.copyOf(presentationSubtypes); }
    public ContentProductionRefDTO ref() { return new ContentProductionRefDTO(producerKey, contractVersion); }
}
