package com.pip.studio.module.external.webpage.model.dto;

/**
 * 外部网页原始响应。
 *
 * @param url  网页地址
 * @param html 原始 HTML
 */
public record WebpageResponse(String url, String html) {

    public static WebpageResponse empty(String url) {
        return new WebpageResponse(url, "");
    }
}
