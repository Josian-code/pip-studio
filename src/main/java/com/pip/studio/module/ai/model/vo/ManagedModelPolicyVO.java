package com.pip.studio.module.ai.model.vo;

import com.pip.studio.common.enums.CreationModelRoleEnum;
import com.pip.studio.common.enums.ModelConnectionProtocolEnum;
import com.pip.studio.module.ai.model.dto.ManagedModelPolicySnapshotDTO;
import com.pip.studio.module.ai.model.dto.ManagedModelSpecDTO;
import io.swagger.v3.oas.annotations.media.Schema;

/** 后台模型策略输出，ID 和控制 CAS 使用字符串；不含秘密或秘密读取接口。 */
public record ManagedModelPolicyVO(
        @Schema(description = "策略 ID") String id,
        @Schema(description = "全局永久策略键") String policyKey,
        @Schema(description = "展示名称") String name,
        @Schema(description = "模型角色") CreationModelRoleEnum role,
        @Schema(description = "已实现外部协议") ModelConnectionProtocolEnum protocol,
        @Schema(description = "不可变条件，不含秘密") ManagedModelSpecDTO spec,
        @Schema(description = "端点身份摘要，不含秘密") String endpointIdentityHash,
        @Schema(description = "不可变调用条件摘要") String configurationHash,
        @Schema(description = "管理开关；不代表生产可调用") boolean enabled,
        @Schema(description = "是否当前角色默认，停用时也保留") boolean selectedDefault,
        @Schema(description = "控制状态 CAS 版本") String version) {
    /** 从 Owner 快照转换，不查询其他表。 */
    public static ManagedModelPolicyVO from(ManagedModelPolicySnapshotDTO value) {
        return new ManagedModelPolicyVO(value.id().toString(), value.policyKey(), value.name(), value.role(),
                value.protocol(), value.spec(), value.endpointIdentityHash(), value.configurationHash(),
                value.enabled(), value.selectedDefault(), value.version().toString());
    }
}
