package com.pip.studio.module.external.publish.wechat.client;

import com.pip.studio.module.external.publish.wechat.model.dto.WechatArticleDraftRequest;
import com.pip.studio.module.external.publish.wechat.model.dto.WechatDraftCreationResult;
import com.pip.studio.module.external.publish.wechat.model.dto.WechatNewspicDraftRequest;

import java.io.IOException;

/**
 * 微信公众号发布协议客户端。
 */
public interface PublishClient {

    /**
     * 按平台账号凭据创建文章草稿。
     *
     * @param draftRequest 文章草稿请求
     * @return 草稿创建结果
     * @throws IOException          文件或请求失败时抛出
     * @throws InterruptedException 请求被中断时抛出
     */
    WechatDraftCreationResult createArticleDraft(WechatArticleDraftRequest draftRequest) throws IOException, InterruptedException;

    /**
     * 按平台账号凭据创建图片草稿。
     *
     * @param draftRequest 图片草稿请求
     * @return 草稿创建结果
     * @throws IOException          文件或请求失败时抛出
     * @throws InterruptedException 请求被中断时抛出
     */
    WechatDraftCreationResult createNewspicDraft(WechatNewspicDraftRequest draftRequest) throws IOException, InterruptedException;
}
