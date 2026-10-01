package com.pip.studio.module.content.model.vo;

import com.pip.studio.module.content.model.dto.CreativeRecoveryDTO;
import io.swagger.v3.oas.annotations.media.Schema;

/** 只返回稳定字符串 ID，不返回原载荷、请求摘要、账户凭据或执行许可。 */
public record CreativeRecoveryVO(
        @Schema(description = "草稿 ID，可空") String briefId,
        @Schema(description = "作品 ID，可空") String itemId,
        @Schema(description = "输入版本 ID，可空") String inputVersionId,
        @Schema(description = "来源 Job ID，可空") String sourceJobId,
        @Schema(description = "生成 Command ID，可空") String commandId,
        @Schema(description = "副本作品 ID，可空") String copiedItemId,
        @Schema(description = "旧来源采用的 Brief ID，可空") String legacySourceBriefId,
        @Schema(description = "旧来源采用的原 Job ID，可空") String legacySourceJobId) {
    /** 保留原六定位响应的直接构造方式。 */
    public CreativeRecoveryVO(String briefId, String itemId, String inputVersionId, String sourceJobId,
            String commandId, String copiedItemId) {
        this(briefId, itemId, inputVersionId, sourceJobId, commandId, copiedItemId, null, null);
    }
    /** 转换 Long 为无损字符串，不扩张查询内容。 */
    public static CreativeRecoveryVO from(CreativeRecoveryDTO value) {
        return new CreativeRecoveryVO(id(value.briefId()), id(value.itemId()), id(value.inputVersionId()),
                id(value.sourceJobId()), id(value.commandId()), id(value.copiedItemId()),
                id(value.legacySourceBriefId()), id(value.legacySourceJobId()));
    }

    private static String id(Long value) {
        return value == null ? null : value.toString();
    }
}
