package com.pip.studio.module.external.publish.wechat.model.dto;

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
 */
public record WechatArticleDraftRequest(
        String appid,
        String secret,
        String title,
        String html,
        String digest,
        Path thumbImagePath,
        String author,
        List<WechatInlineImage> inlineImages
) {
}
