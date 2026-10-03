package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** Brief 的可解释缺口，不能通过客户端标记已解决绕过生成或发布门禁。 */
@Getter
@RequiredArgsConstructor
public enum CreativeBriefIssueEnum {
    METHOD_REQUIRED("methodRequired", "请选择创作方式"),
    CONTENT_TYPE_REQUIRED("contentTypeRequired", "请选择内容形式"),
    ACCOUNT_REQUIRED("accountRequired", "社交媒体创作需要选择账号"),
    INTENT_REQUIRED("intentRequired", "请描述想创作的内容"),
    INSPIRATION_REQUIRED("inspirationRequired", "请选择灵感内容"),
    LINK_REQUIRED("linkRequired", "请提供参考原文链接"),
    REPLICA_METHOD_REQUIRED("replicaMethodRequired", "请先查看已读来源并确认自己的复刻方法，或明确跳过分析"),
    MATERIAL_REQUIRED("materialRequired", "请选择用于创作的空间素材"),
    MATERIAL_SOURCE_ROLE_REQUIRED("materialSourceRoleRequired", "请为每份文字或上传资料选择用途"),
    DIMENSIONS_INCOMPLETE("dimensionsIncomplete", "图片宽度和高度需要一起填写"),
    PRESERVATION_CONFLICT("preservationConflict", "要求保留的内容与禁用表达冲突"),
    SOURCE_RESOLUTION_PENDING("sourceResolutionPending", "来源尚未完成读取范围和使用条件确认"),
    SOURCE_REVALIDATION_PENDING("sourceRevalidationPending", "已采用来源证据，生成前仍需核对使用条件和媒体可用性"),
    FACT_CONFLICT_UNRESOLVED("factConflictUnresolved", "资料中的事实冲突尚未由用户明确处理"),
    PLATFORM_CONSTRAINTS_PENDING("platformConstraintsPending", "平台生成规格尚待有效规则核实"),
    GENERATION_POLICY_PENDING("generationPolicyPending", "模型策略和预算控制尚未接入统一创作"),
    INPUT_FREEZE_PENDING("inputFreezePending", "创作输入尚未冻结为不可变版本"),
    PRODUCTION_UNIMPLEMENTED("productionUnimplemented", "此内容形式的生产能力尚未接入");

    /** 稳定协议值。 */
    @JsonValue private final String value;
    /** 中文说明。 */
    private final String desc;
}
