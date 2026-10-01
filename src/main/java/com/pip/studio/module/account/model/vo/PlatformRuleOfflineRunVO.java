package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.PlatformRuleOfflineRunDTO;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/** 已持久记录的离线验证；成功仅表示合成样例和本实例代码声明一致。 */
public record PlatformRuleOfflineRunVO(
        @Schema(description = "验证记录 ID，十进制字符串") String id,
        @Schema(description = "管理员原请求 UUID") String requestId,
        @Schema(description = "场景键") String sceneKey,
        @Schema(description = "检查时的适配器键") String adapterKey,
        @Schema(description = "不含原始样例的检查结论") PlatformRuleOfflineCheckVO result,
        @Schema(description = "服务端记录创建时间") LocalDateTime createTime
) {
    /** 从持久化记录的 Owner 快照转换，不重算过期规则。 */
    public static PlatformRuleOfflineRunVO from(PlatformRuleOfflineRunDTO value) {
        return new PlatformRuleOfflineRunVO(String.valueOf(value.id()), value.requestId(), value.sceneKey(),
                value.adapterKey(), PlatformRuleOfflineCheckVO.from(value.result()), value.createTime());
    }
}
