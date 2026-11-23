package com.pip.studio.module.ai.model.vo;

import com.pip.studio.common.enums.CreationModelRoleEnum;
import com.pip.studio.common.enums.CreationModelSourceEnum;
import com.pip.studio.common.enums.ModelConnectionProtocolEnum;
import com.pip.studio.common.enums.ModelSelectionReasonEnum;
import com.pip.studio.module.ai.model.dto.ModelSelectionPreviewDTO;
import com.pip.studio.module.ai.model.dto.ImageModelPriceSpecDTO;
import com.pip.studio.module.ai.model.dto.TextModelPriceSpecDTO;
import io.swagger.v3.oas.annotations.media.Schema;

/** 模型选择预检，不返回部署端点、秘密或可执行许可。 */
public record ModelSelectionPreviewVO(
        @Schema(description = "模型角色") CreationModelRoleEnum role,
        @Schema(description = "明确模型来源") CreationModelSourceEnum source,
        @Schema(description = "所选策略/Profile ID，可能为空") String configurationId,
        @Schema(description = "查询时控制/配置版本，可能为空") String configurationVersion,
        @Schema(description = "配置摘要，不能作为执行授权") String configurationHash,
        @Schema(description = "展示名称") String name,
        @Schema(description = "模型名称") String model,
        @Schema(description = "本地已实现协议，可能为空") ModelConnectionProtocolEnum protocol,
        @Schema(description = "本地配置是否齐备；不是 generationReady") boolean configurationReady,
        @Schema(description = "本版创作是否支持冻结并报价此来源；不保证预算或供应商在线") boolean generationReady,
        @Schema(description = "本地配置检查结果") ModelSelectionReasonEnum reason,
        @Schema(description = "供应商数据处理说明") String dataHandlingNotice,
        @Schema(description = "已登记的文本额度价格；空不是免费，也不表示生成就绪") TextModelPriceSpecDTO textPrice,
        @Schema(description = "已登记的图片单张额度价格；空不是免费，也不表示生成就绪") ImageModelPriceSpecDTO imagePrice) {
    /** DTO 转 HTTP，无损传输 ID，不自动开启生成。 */
    public static ModelSelectionPreviewVO from(ModelSelectionPreviewDTO value) {
        return new ModelSelectionPreviewVO(value.role(), value.source(),
                value.configurationId() == null ? null : value.configurationId().toString(),
                value.configurationVersion() == null ? null : value.configurationVersion().toString(),
                value.configurationHash(), value.name(), value.model(), value.protocol(),
                value.reason() == ModelSelectionReasonEnum.CONFIGURED,
                value.reason() == ModelSelectionReasonEnum.CONFIGURED && (value.source() == CreationModelSourceEnum.MANAGED
                        || value.protocol() == ModelConnectionProtocolEnum.TEXT_OPENAI || value.protocol() != null && value.protocol().isImage()),
                value.reason(), value.dataHandlingNotice(),
                value.textPrice(), value.imagePrice());
    }
}
