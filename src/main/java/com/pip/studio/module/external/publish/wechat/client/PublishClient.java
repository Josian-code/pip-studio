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

    /**
     * 带外部调用前检查的文章草稿协议入口；旧调用方继续使用无检查重载。
     *
     * @param draftRequest 文章草稿请求
     * @param beforeExternalCall 每次网络副作用前执行的检查器
     * @return 草稿创建结果
     * @throws IOException 文件或请求失败时抛出
     * @throws InterruptedException 请求被中断时抛出
     */
    default WechatDraftCreationResult createArticleDraft(WechatArticleDraftRequest draftRequest,
            Runnable beforeExternalCall) throws IOException, InterruptedException {
        return createArticleDraft(draftRequest);
    }

    /** 带普通外部调用检查和发布副作用检查的文章草稿入口。 */
    default WechatDraftCreationResult createArticleDraft(WechatArticleDraftRequest draftRequest,
            Runnable beforeExternalCall, Runnable beforeExternalEffect) throws IOException, InterruptedException {
        beforeExternalCall.run();
        return createArticleDraft(draftRequest, beforeExternalEffect);
    }

    /**
     * 带外部调用前检查的图片草稿协议入口；旧调用方继续使用无检查重载。
     *
     * @param draftRequest 图片草稿请求
     * @param beforeExternalCall 每次网络副作用前执行的检查器
     * @return 草稿创建结果
     * @throws IOException 文件或请求失败时抛出
     * @throws InterruptedException 请求被中断时抛出
     */
    default WechatDraftCreationResult createNewspicDraft(WechatNewspicDraftRequest draftRequest,
            Runnable beforeExternalCall) throws IOException, InterruptedException {
        return createNewspicDraft(draftRequest);
    }

    /** 带普通外部调用检查和发布副作用检查的图片草稿入口。 */
    default WechatDraftCreationResult createNewspicDraft(WechatNewspicDraftRequest draftRequest,
            Runnable beforeExternalCall, Runnable beforeExternalEffect) throws IOException, InterruptedException {
        beforeExternalCall.run();
        return createNewspicDraft(draftRequest, beforeExternalEffect);
    }
}
