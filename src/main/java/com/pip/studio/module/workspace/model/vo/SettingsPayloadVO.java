package com.pip.studio.module.workspace.model.vo;

import com.pip.studio.module.user.model.vo.UserSessionVO;
import com.pip.studio.module.user.model.vo.UserShellAccountVO;
import com.pip.studio.module.user.model.vo.UserShellUserVO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 设置页聚合响应。
 */
@Value
@Builder
@Schema(name = "SettingsPayloadVO", description = "设置页聚合响应")
public class SettingsPayloadVO {

    @Schema(description = "是否请求成功")
    Boolean ok;

    @Schema(description = "会话快照")
    UserSessionVO session;

    @Schema(description = "当前用户")
    UserShellUserVO user;

    @Schema(description = "当前激活账号")
    UserShellAccountVO account;

    @Schema(description = "当前编辑账号")
    UserShellAccountVO selectedAccount;

    @Schema(description = "当前编辑账号 ID")
    Long selectedAccountId;

    @Schema(description = "账号表单模式")
    String accountFormMode;

    @Schema(description = "当前用户账号列表")
    List<UserShellAccountVO> accounts;

    @Schema(description = "主题选项")
    List<SettingsOptionVO> themes;

    @Schema(description = "写作人格选项")
    List<SettingsPersonaOptionVO> personas;

    @Schema(description = "风格库列表")
    List<SettingsStyleVO> styles;

    @Schema(description = "操作提示")
    String message;
}
