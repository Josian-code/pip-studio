package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.PlatformConfigImportResultDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 原始导入回执，不把后来变化的规则状态误报为导入时状态。 */
public record PlatformConfigImportResultVO(
        @Schema(description = "导入回执 ID，十进制字符串") String importId,
        @Schema(description = "原管理员范围内永久请求键") String requestId,
        @Schema(description = "已导入规范包摘要") String packageHash,
        @Schema(description = "真实平台键") String platformKey,
        @Schema(description = "是否本次创建了停用平台") boolean createdPlatform,
        @Schema(description = "本次创建的规则草稿引用；当前生命周期另查规则详情") List<DraftVO> rules
) {
    /** 新建规则的原始回执，不返回私人资料或原始证据结论。 */
    public record DraftVO(
            @Schema(description = "场景键") String sceneKey,
            @Schema(description = "是否本次创建了停用场景") boolean createdScene,
            @Schema(description = "原草稿 ID，十进制字符串") String ruleBundleId,
            @Schema(description = "规则业务版本号") int versionNo,
            @Schema(description = "导入时规范规则摘要") String ruleHash,
            @Schema(description = "尚未核实的公开资料线索，不能当作联调证据") List<ReferenceVO> references
    ) {}

    /** 引用不携带已读时间、身份或已验证标记。 */
    public record ReferenceVO(
            @Schema(description = "officialDocument/sourceCode") String sourceType,
            @Schema(description = "无参数 HTTPS 地址或受限源码相对路径") String sourceReference
    ) {}

    /** 保留原提交结果，ID 不转换为 JavaScript 浮点数。 */
    public static PlatformConfigImportResultVO from(PlatformConfigImportResultDTO value) {
        return new PlatformConfigImportResultVO(value.importId().toString(), value.requestId(), value.packageHash(),
                value.platformKey(), value.createdPlatform(), value.rules().stream().map(rule -> new DraftVO(
                        rule.sceneKey(), rule.createdScene(), rule.ruleBundleId().toString(), rule.versionNo(),
                        rule.ruleHash(), rule.references().stream().map(reference -> new ReferenceVO(
                                reference.sourceType().getValue(), reference.sourceReference())).toList())).toList());
    }
}
