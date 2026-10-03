package com.pip.studio.common.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 平台配置管理审计动作，不从 Swagger 文案推断，不作为业务状态机。 */
@Getter
@RequiredArgsConstructor
public enum PlatformAdminActionEnum {
    SAVE_PLATFORM("socialPlatform.save", "保存平台资料", "savePlatform", "social_platform"),
    CONTROL_CAPABILITIES("socialPlatform.capabilities.control", "维护平台运行能力",
            "controlCapabilities", "social_platform"),
    SAVE_SCENE("socialPlatform.scene.save", "保存场景资料", "saveScene", "platform_scene"),
    EMERGENCY_DISABLE_SCENE("socialPlatform.scene.emergencyDisable", "紧急停用场景",
            "emergencyDisable", "platform_scene"),
    SAVE_DRAFT("socialPlatform.rule.saveDraft", "保存规则草稿", "saveDraft", "platform_rule_bundle"),
    SUBMIT_RULE_FOR_REVIEW("socialPlatform.rule.submitForReview", "提交规则评审",
            "submitRuleForReview", "platform_rule_transition"),
    VERIFY_RULE("socialPlatform.rule.verify", "签署规则验证",
            "verifyRule", "platform_rule_verification"),
    APPROVE_RULE_CANARY("socialPlatform.rule.canary.approve", "批准规则灰度",
            "approveRuleCanary", "platform_rule_canary"),
    REVOKE_RULE_CANARY("socialPlatform.rule.canary.revoke", "撤销规则灰度",
            "revokeRuleCanary", "platform_rule_canary"),
    ACTIVATE_RULE("socialPlatform.rule.activate", "激活平台规则",
            "activateRule", "platform_rule_bundle"),
    ROLLBACK_RULE("socialPlatform.rule.rollback", "回滚平台规则",
            "rollbackRule", "platform_rule_bundle"),
    APPROVE_PRODUCTION("socialPlatform.production.approve", "批准平台生产上线",
            "approveProduction", "platform_production_approval"),
    CONTROL_PRODUCTION("socialPlatform.production.control", "控制正式平台状态",
            "controlProductionPlatform", "social_platform"),
    OPEN_PRODUCTION_SCENE("socialPlatform.production.scene.open", "开放正式发布场景",
            "openProductionScene", "platform_scene"),
    CONTROL_TEST_PLATFORM("socialPlatform.test.control", "控制测试平台状态",
            "controlTestPlatform", "social_platform"),
    OPEN_TEST_SCENE("socialPlatform.test.scene.open", "开放测试场景",
            "openTestScene", "platform_scene"),
    ISSUE_TEST_GRANT("socialPlatform.rule.issueTestGrant", "签发规则测试资格",
            "issueTestGrant", "platform_rule_test_grant"),
    REVOKE_TEST_GRANT("socialPlatform.rule.revokeTestGrant", "撤销规则测试资格",
            "revokeTestGrant", "platform_rule_test_grant"),
    RECORD_OFFLINE_RUN("socialPlatform.rule.recordOfflineRun", "记录离线规则检查",
            "record", "platform_validation_run"),
    REFRESH_DICTIONARY("socialPlatform.dictionary.refresh", "刷新平台动态字典",
            "refresh", "platform_dictionary_refresh_run"),
    RECORD_DELIVERY_OBSERVATION("socialPlatform.rule.recordDeliveryObservation", "登记已发生的草稿回执观察",
            "recordObservation", "platform_validation_run"),
    APPEND_EVIDENCE("socialPlatform.evidence.append", "登记资料证据", "append", "platform_evidence"),
    IMPORT_DRAFTS("socialPlatform.config.importDrafts", "导入配置草稿", "importDrafts", "platform_config_import"),
    EXPORT_PACKAGE("socialPlatform.config.export", "导出全局配置", "exportPackage", "social_platform");

    /** 固定审计动作码。 */
    private final String value;
    /** 中文动作说明。 */
    private final String desc;
    /** 当前 Owner 方法名，只用于审计切点匹配。 */
    private final String methodName;
    /** 审计资源类型。 */
    private final String resourceType;
}
