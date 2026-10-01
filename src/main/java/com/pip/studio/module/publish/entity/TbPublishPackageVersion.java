package com.pip.studio.module.publish.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 平台适配后的不可变发布包版本；确认后不得原地修改可见载荷。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_publish_package_version")
public class TbPublishPackageVersion extends BaseEntity {
    @TableField("f_workspace_id") @Schema(description = "所属空间")
    private Long workspaceId;
    @TableField("f_publish_package_id") @Schema(description = "发布包头")
    private Long publishPackageId;
    @TableField("f_plan_target_id") @Schema(description = "来源计划目标")
    private Long planTargetId;
    @TableField("f_version_no") @Schema(description = "包内单调版本号")
    private Integer versionNo;
    @TableField("f_content_body_id") @Schema(description = "冻结正文引用")
    private Long contentBodyId;
    @TableField("f_platform_account_id") @Schema(description = "明确账号")
    private Long platformAccountId;
    @TableField("f_platform_key") @Schema(description = "平台键")
    private String platformKey;
    @TableField("f_scene_key") @Schema(description = "场景键")
    private String sceneKey;
    @TableField("f_scene_version") @Schema(description = "场景 CAS 快照")
    private Long sceneVersion;
    @TableField("f_rule_bundle_id") @Schema(description = "规则版本 ID")
    private Long ruleBundleId;
    @TableField("f_rule_version_no") @Schema(description = "规则业务版本")
    private Integer ruleVersionNo;
    @TableField("f_rule_hash") @Schema(description = "规则摘要")
    private String ruleHash;
    @TableField("f_adapter_key") @Schema(description = "适配器键")
    private String adapterKey;
    @TableField("f_test_grant_id") @Schema(description = "目标绑定的受限联调资格；正常生效规则为空")
    private Long testGrantId;
    @TableField("f_status") @Schema(description = "needsInput/ready/confirmed/invalidated")
    private String status;
    @TableField("f_payload_json") @Schema(description = "冻结平台载荷 JSON")
    private String payloadJson;
    @TableField("f_media_manifest_json") @Schema(description = "冻结媒体清单 JSON")
    private String mediaManifestJson;
    @TableField("f_difference_json") @Schema(description = "相对母稿的字段/样式/媒体差异")
    private String differenceJson;
    @TableField("f_payload_hash") @Schema(description = "服务器计算的最终载荷摘要")
    private String payloadHash;
    @TableField("f_request_id") @Schema(description = "发布包准备请求键")
    private String requestId;
    @TableField("f_request_hash") @Schema(description = "发布包准备请求摘要")
    private String requestHash;
    @TableField("f_request_type") @Schema(description = "prepare/reprepare")
    private String requestType;
    @TableField("f_expected_target_version") @Schema(description = "原请求提交时携带的目标 CAS")
    private Long expectedTargetVersion;
    @TableField("f_expected_current_version_id") @Schema(description = "原 reprepare 请求携带的当前包版本 CAS")
    private Long expectedCurrentVersionId;
    @TableField("f_protocol_binding_snapshot_json") @Schema(description = "configured 原执行目标和核实版本，无秘密；fixed 历史为空")
    private String protocolBindingSnapshotJson;
    @TableField("f_execution_contract_hash") @Schema(description = "独立的原执行约束摘要，不替代 payloadHash")
    private String executionContractHash;
    @TableField("f_policy_snapshot_json") @Schema(description = "准备时策略快照")
    private String policySnapshotJson;
    @TableField("f_meta_json") @Schema(description = "非秘密扩展元数据")
    private String metaJson;
    @TableField("f_create_user_id") @Schema(description = "创建操作者")
    private Long createUserId;
    @TableField("f_update_user_id") @Schema(description = "更新操作者")
    private Long updateUserId;
}
