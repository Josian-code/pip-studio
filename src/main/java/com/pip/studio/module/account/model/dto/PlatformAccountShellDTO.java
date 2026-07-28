package com.pip.studio.module.account.model.dto;

import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 公众号账号 Shell 快照，用于 Service 间传输。
 */
@Value
@Builder
public class PlatformAccountShellDTO {

    Long id;

    Long workspaceId;

    String platformKey;

    String platformLabel;

    String name;

    String externalAccountId;

    String authStatus;

    Boolean active;

    List<String> topics;

    String styleProfile;

    String writingPersona;

    String writingPersonaLabel;

    String defaultTheme;

    String defaultThemeLabel;

    String audience;

    String tone;

    String notes;

    Integer stickerDefaultImageCount;

    String stickerDefaultRatio;

    Integer stickerDefaultCaptionWords;

    String stickerNotes;

    String wechatAuthor;

    String wechatAppId;

    String wechatSecret;
}
