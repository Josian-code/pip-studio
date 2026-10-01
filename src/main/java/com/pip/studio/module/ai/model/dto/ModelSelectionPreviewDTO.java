package com.pip.studio.module.ai.model.dto;

import com.pip.studio.common.enums.CreationModelRoleEnum;
import com.pip.studio.common.enums.CreationModelSourceEnum;
import com.pip.studio.common.enums.ModelConnectionProtocolEnum;
import com.pip.studio.common.enums.ModelSelectionReasonEnum;
import io.swagger.v3.oas.annotations.media.Schema;

/** 只读配置预检，不是冻结输入、报价或可调用凭证；秘密和 Base URL 不进入该 DTO。 */
public record ModelSelectionPreviewDTO(
        @Schema(description = "创作模型角色") CreationModelRoleEnum role,
        @Schema(description = "已明确选择的模型来源") CreationModelSourceEnum source,
        @Schema(description = "策略或空间 Profile ID；没有托管默认时为空") Long configurationId,
        @Schema(description = "查询时控制/配置 CAS 版本") Long configurationVersion,
        @Schema(description = "不含秘密的配置摘要；不是完整创作 inputHash") String configurationHash,
        @Schema(description = "模型配置展示名") String name,
        @Schema(description = "模型名称") String model,
        @Schema(description = "已实现的协议；无法解析时为空") ModelConnectionProtocolEnum protocol,
        @Schema(description = "本地配置结论；不表示供应商在线或真实可生成") ModelSelectionReasonEnum reason,
        @Schema(description = "管理员登记的数据处理说明，或明确的未核实提示") String dataHandlingNotice,
        @Schema(description = "托管文本已登记的内部额度价格；空表示尚无可用价格，不是免费") TextModelPriceSpecDTO textPrice,
        @Schema(description = "托管图片已登记的内部单张额度价格；空不是免费") ImageModelPriceSpecDTO imagePrice) {
}
