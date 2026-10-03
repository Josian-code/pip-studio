package com.pip.studio.module.external.publish.wechat.model.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.pip.studio.module.external.account.model.dto.PlatformCredentialContextDTO;
import java.nio.file.Path;
import java.util.List;

/**
 * 微信公众号文章草稿创建请求。
 *
 * @param appid          平台 AppID
 * @param secret         平台 Secret
 * @param title          草稿标题
 * @param html           草稿正文 HTML
 * @param digest         草稿摘要
 * @param thumbImagePath 封面图片本地路径
 * @param author         作者
 * @param inlineImages   正文图片上传映射
 * @param credentialContext 实际读取凭据的空间、账号与版本，不允许空值兜底
 */
public record WechatArticleDraftRequest(
        String appid,
        @JsonIgnore String secret,
        String title,
        String html,
        String digest,
        Path thumbImagePath,
        String author,
        List<WechatInlineImage> inlineImages,
        PlatformCredentialContextDTO credentialContext
) {
    /** 外部协议请求不得通过日志输出秘密、正文或本地媒体路径。 */
    @Override
    public String toString() {
        return "WechatArticleDraftRequest[redacted]";
    }
}
