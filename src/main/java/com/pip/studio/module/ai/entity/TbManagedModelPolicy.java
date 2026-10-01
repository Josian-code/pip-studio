package com.pip.studio.module.ai.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import com.pip.studio.config.mybatis.handler.PostgresJsonbTypeHandler;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 全局托管模型不可变版本，只有启停和默认选择是可变控制事实。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "tb_managed_model_policy", autoResultMap = true)
public class TbManagedModelPolicy extends BaseEntity {
    /** 永久策略键。 */
    @TableField("f_policy_key") private String policyKey;
    /** 展示名称，创建后随策略冻结。 */
    @TableField("f_name") private String name;
    /** strategy/executor/image。 */
    @TableField("f_role") private String role;
    /** 注册的外部协议标识。 */
    @TableField("f_protocol") private String protocol;
    /** JSONB 规范化调用条件，不含秘密。 */
    @TableField(value = "f_spec_json", typeHandler = PostgresJsonbTypeHandler.class) private String specJson;
    /** 部署端点身份摘要。 */
    @TableField("f_endpoint_identity_hash") private String endpointIdentityHash;
    /** 角色、协议、端点和调用条件的 SHA-256 摘要。 */
    @TableField("f_configuration_hash") private String configurationHash;
    /** 是否允许后续使用。 */
    @TableField("f_enabled") private Boolean enabled;
    /** 是否该角色默认；停用不清除默认指针。 */
    @TableField("f_selected_default") private Boolean selectedDefault;
    /** 创建管理员。 */
    @TableField("f_create_user_id") private Long createUserId;
    /** 最近修改控制状态的管理员。 */
    @TableField("f_update_user_id") private Long updateUserId;
}
