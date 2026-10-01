package com.pip.studio.module.inspiration.model.vo;

import com.pip.studio.module.inspiration.model.dto.CreationAccountSuggestionDTO;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** 灵感到账号的只读建议，来源形式与输出形式分开呈现。 */
public record CreationAccountSuggestionVO(
        @Schema(description = "账号 ID，十进制字符串") String accountId,
        @Schema(description = "账号实际发布平台") String platformKey,
        @Schema(description = "平台名称") String platformName,
        @Schema(description = "账号名称") String accountName,
        @Schema(description = "目标受众摘要") String audienceSummary,
        @Schema(description = "当前本地有基础可准备场景的图文/图片形式，不代表成品已通过媒体检查") List<String> contentTypes,
        @Schema(description = "画像相关性理由") List<String> reasons,
        @Schema(description = "发送前需处理的缺口，不作为生成限制") List<String> attentionReasons) {
    /** 无损转换账号 ID，不暴露画像全文或凭据。 */
    public static CreationAccountSuggestionVO from(CreationAccountSuggestionDTO value) {
        return new CreationAccountSuggestionVO(String.valueOf(value.accountId()), value.platformKey(),
                value.platformName(), value.accountName(), value.audienceSummary(), value.contentTypes(),
                value.reasons(), value.attentionReasons());
    }
}
