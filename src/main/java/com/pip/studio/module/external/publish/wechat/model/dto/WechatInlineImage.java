package com.pip.studio.module.external.publish.wechat.model.dto;

import java.nio.file.Path;

/**
 * 微信正文内联图片上传映射。
 *
 * @param sourceUrl 原正文图片地址
 * @param imagePath 待上传图片本地路径
 */
public record WechatInlineImage(String sourceUrl, Path imagePath) {
}
