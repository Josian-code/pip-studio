package com.pip.studio.module.account.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import com.pip.studio.config.mybatis.handler.PostgresJsonbTypeHandler;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 追加式规则检查与回执关联记录；受控回执仍需独立验证，不授权规则生效。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "tb_platform_validation_run", autoResultMap = true)
public class TbPlatformValidationRun extends BaseEntity {
    @TableField("f_scene_key") @Schema(description = "场景稳定身份")
    private String sceneKey;
    @TableField("f_rule_bundle_id") @Schema(description = "明确的规则版本")
    private Long ruleBundleId;
    @TableField("f_rule_hash") @Schema(description = "检查时规则摘要")
    private String ruleHash;
    @TableField("f_rule_version") @Schema(description = "检查时规则 CAS")
    private Long ruleVersion;
    @TableField("f_scene_version") @Schema(description = "检查时场景 CAS")
    private Long sceneVersion;
    @TableField("f_run_type")
    @Schema(description = "offline/deliveryObservation/controlledDraftReceipt/controlledSubmissionReceipt/controlledAttemptOutcome；投稿受理不是审核通过")
    private String runType;
    @TableField("f_workspace_id") @Schema(description = "投递观察的空间；离线记录为空")
    private Long workspaceId;
    @TableField("f_platform_account_id") @Schema(description = "投递观察的账号；离线记录为空")
    private Long platformAccountId;
    @TableField("f_package_version_id") @Schema(description = "观察的不可变发布包版本")
    private Long packageVersionId;
    @TableField("f_attempt_id") @Schema(description = "观察的正式发布尝试")
    private Long attemptId;
    @TableField("f_receipt_id") @Schema(description = "草稿或受控异常的内部观察回执，按记录类型去重")
    private Long receiptId;
    @TableField("f_test_grant_id") @Schema(description = "受控成功/异常记录的原联调资格；普通观察与离线检查为空")
    private Long testGrantId;
    @TableField("f_adapter_key") @Schema(description = "检查时适配器键")
    private String adapterKey;
    @TableField("f_adapter_version")
    @Schema(description = "离线检查为本 API 声明版本；投递观察为原 Attempt 执行 Worker 版本，可空")
    private Integer adapterVersion;
    @TableField("f_passed") @Schema(description = "仅离线检查结论；成功/异常回执关联固定为 false")
    private Boolean passed;
    @TableField("f_request_id") @Schema(description = "管理员原请求 UUID")
    private String requestId;
    @TableField("f_input_hash") @Schema(description = "原请求条件摘要，不含明文样例")
    private String inputHash;
    @TableField(value = "f_result_json", typeHandler = PostgresJsonbTypeHandler.class)
    @Schema(description = "脱敏样例结果 JSON，不含原始字段")
    private String resultJson;
    @TableField("f_create_user_id") @Schema(description = "真实登记管理员")
    private Long createUserId;
}
