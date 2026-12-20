package com.pip.studio.module.publish.service.adapter;

/** 本地交接必须同时匹配已部署的适配器、平台和策略。 */
public final class LocalHandoff {
    private LocalHandoff() {}

    public static boolean supports(String platform, String adapter) {
        return GalleryHandoffAdapter.isLocal(platform, adapter) || ArticleHandoffAdapter.isLocal(platform, adapter);
    }

    public static boolean supports(String platform, String adapter, String strategy) {
        return GalleryHandoffAdapter.isLocal(platform, adapter) && GalleryHandoffAdapter.STRATEGY.equals(strategy)
                || ArticleHandoffAdapter.isLocal(platform, adapter) && ArticleHandoffAdapter.STRATEGY.equals(strategy);
    }
}
