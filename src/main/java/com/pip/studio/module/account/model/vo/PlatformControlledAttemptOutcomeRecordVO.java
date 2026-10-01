package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.PlatformControlledAttemptOutcomeRecordDTO;
import com.pip.studio.module.publish.model.vo.PublishControlledAttemptOutcomeVO;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

/** 可恢复的异常观察；所有 ID/CAS 以字符串返回，不表示规则验证通过。 */
public record PlatformControlledAttemptOutcomeRecordVO(
        @Schema(description = "追加式观察 ID") String id,
        @Schema(description = "登记原请求 UUID") String requestId,
        @Schema(description = "原受控测试 Workspace ID") String workspaceId,
        @Schema(description = "原发布场景键") String sceneKey,
        @Schema(description = "原冻结规则包 ID") String ruleBundleId,
        @Schema(description = "原冻结规则摘要") String ruleHash,
        @Schema(description = "登记时规则 CAS") String ruleVersion,
        @Schema(description = "登记时场景 CAS") String sceneVersion,
        @Schema(description = "publish Owner 的内部异常核对；不含平台最终结果") PublishControlledAttemptOutcomeVO outcome,
        @Schema(description = "服务端登记时间") LocalDateTime createTime
) {
    /** 将 Owner 事实转换为不损失大整数精度的后台响应。 */
    public static PlatformControlledAttemptOutcomeRecordVO from(PlatformControlledAttemptOutcomeRecordDTO value) {
        return new PlatformControlledAttemptOutcomeRecordVO(String.valueOf(value.id()), value.requestId(),
                String.valueOf(value.workspaceId()), value.sceneKey(), String.valueOf(value.ruleBundleId()),
                value.ruleHash(), String.valueOf(value.ruleVersion()), String.valueOf(value.sceneVersion()),
                PublishControlledAttemptOutcomeVO.from(value.outcome()), value.createTime());
    }
}
