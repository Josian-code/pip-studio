package com.pip.studio.module.publish.model.vo;

import com.pip.studio.module.publish.model.dto.PublishProviderStatusDTO;
import io.swagger.v3.oas.annotations.media.Schema;

/** 受控测试回调的脱敏结果，不回传原始平台载荷。 */
public record PublishProviderStatusVO(
        @Schema(description = "已保存的审核回执 ID") String receiptId,
        @Schema(description = "审核状态") String status,
        @Schema(description = "平台事件序号") long providerSequence,
        @Schema(description = "是否为当前最高序号结果") boolean current
) {
    public static PublishProviderStatusVO from(PublishProviderStatusDTO value) {
        return new PublishProviderStatusVO(value.receiptId().toString(), value.status(),
                value.providerSequence(), value.current());
    }
}
