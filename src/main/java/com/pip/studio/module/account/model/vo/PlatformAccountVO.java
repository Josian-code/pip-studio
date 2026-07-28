package com.pip.studio.module.account.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 平台账号响应。
 */
@Value
@Builder
@Schema(name = "PlatformAccountVO", description = "平台账号响应")
public class PlatformAccountVO {

    @Schema(description = "平台账号 ID")
    Long id;

    @Schema(description = "平台标识")
    String platformKey;

    @Schema(description = "平台展示名称")
    String platformLabel;

    @Schema(description = "账号名称")
    String name;

    @Schema(description = "是否为当前激活账号")
    Boolean active;

    @Schema(description = "长期主题方向")
    List<String> topics;

    @Schema(description = "写作风格说明")
    String styleProfile;

    @Schema(description = "写作人格")
    String writingPersona;

    @Schema(description = "写作人格展示名称")
    String writingPersonaLabel;

    @Schema(description = "默认排版主题")
    String defaultTheme;

    @Schema(description = "默认排版主题展示名称")
    String defaultThemeLabel;

    @Schema(description = "目标受众")
    String audience;

    @Schema(description = "语气")
    String tone;

    @Schema(description = "补充说明")
    String notes;

    @Schema(description = "贴图默认图片数量")
    Integer stickerDefaultImageCount;

    @Schema(description = "贴图默认图片比例")
    String stickerDefaultRatio;

    @Schema(description = "贴图默认单图文案字数")
    Integer stickerDefaultCaptionWords;

    @Schema(description = "贴图补充说明")
    String stickerNotes;

    @Schema(description = "公众号作者署名")
    String wechatAuthor;

    @Schema(description = "微信 AppId")
    String wechatAppId;

    @Schema(description = "已脱敏微信 AppSecret")
    String wechatSecret;
}
