package com.pip.studio.module.account.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.ToString;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 保存平台账号配置请求。
 */
@Data
@Schema(name = "PlatformAccountSaveForm", description = "保存平台账号配置请求")
public class PlatformAccountSaveForm {

    @Schema(description = "工作空间 ID，省略时解析已有默认空间；服务端校验成员及账号管理权限")
    private Long workspaceId;

    @Schema(description = "平台账号 ID")
    private Long accountId;

    @Schema(description = "公众号账号名称")
    private String name;

    @Schema(description = "微信 AppID")
    private String wechatAppid;

    @Schema(description = "旧回显字段，仅接受空值或已配置占位符；新秘密必须通过凭据确认入口提交")
    @ToString.Exclude
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String wechatSecret;

    @Schema(description = "微信作者署名")
    private String wechatAuthor;

    @Schema(description = "主题方向，多行文本")
    private String topics;

    @Schema(description = "写作风格说明")
    private String styleProfile;

    @Schema(description = "写作人格")
    private String writingPersona;

    @Schema(description = "默认排版主题")
    private String defaultTheme;

    @Schema(description = "目标读者")
    private String audience;

    @Schema(description = "写作语气")
    private String tone;

    @Schema(description = "补充说明")
    private String notes;

    @Schema(description = "贴图默认图片数量")
    private Integer stickerDefaultImageCount;

    @Schema(description = "贴图默认图片比例")
    private String stickerDefaultRatio;

    @Schema(description = "贴图默认文案字数")
    private Integer stickerDefaultCaptionWords;

    @Schema(description = "贴图补充说明")
    private String stickerNotes;

}
