package com.pip.studio.module.content.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import com.pip.studio.config.mybatis.handler.PostgresJsonbTypeHandler;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 只记录一次已采用方向与 Brief 归属；未采用候选仍只存在 Redis。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "tb_creative_brief_adoption", autoResultMap = true)
public class TbCreativeBriefAdoption extends BaseEntity {
    @TableField("f_workspace_id") private Long workspaceId;
    @TableField("f_create_user_id") private Long createUserId;
    @TableField("f_request_id") private String requestId;
    @TableField("f_request_hash") private String requestHash;
    @TableField("f_brief_id") private Long briefId;
    @TableField("f_hotspot_item_id") private Long hotspotItemId;
    @TableField("f_session_id") private String sessionId;
    @TableField("f_candidate_id") private Long candidateId;
    @TableField(value = "f_selected_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String selectedJson;
}
