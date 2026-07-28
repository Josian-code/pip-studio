package com.pip.studio.module.external.publish.wechat.model.dto;

/**
 * 微信草稿创建结果。
 *
 * @param mediaId          微信草稿 media_id
 * @param imageCount       图片草稿图片数量
 * @param inlineImageCount 图文正文内联图片上传数量
 */
public record WechatDraftCreationResult(
        String mediaId,
        int imageCount,
        int inlineImageCount
) {
}
