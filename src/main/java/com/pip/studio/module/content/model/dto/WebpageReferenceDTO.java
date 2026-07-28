package com.pip.studio.module.content.model.dto;

/**
 * 内容业务使用的网页引用摘要。
 *
 * @param url      网页地址
 * @param title    网页标题
 * @param markdown Markdown 风格正文摘要
 */
public record WebpageReferenceDTO(String url, String title, String markdown) {

    public static WebpageReferenceDTO empty(String url) {
        return new WebpageReferenceDTO(url, "", "");
    }
}
