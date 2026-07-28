package com.pip.studio.module.external.publish.wechat.model.dto;

import java.nio.file.Path;
import java.util.List;

/**
 * 微信公众号图片草稿创建请求。
 *
 * @param appid      平台 AppID
 * @param secret     平台 Secret
 * @param title      草稿标题
 * @param imagePaths 待上传图片本地路径列表
 * @param content    草稿正文
 */
public record WechatNewspicDraftRequest(
        String appid,
        String secret,
        String title,
        List<Path> imagePaths,
        String content
) {
}
