package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 实际取得的来源范围，不表示事实核验、版权许可或模型已经理解。 */
@Getter
@RequiredArgsConstructor
public enum CreativeSourceScopeEnum {
    USER_TEXT("userText", "用户提供的文字"),
    DOCUMENT_TEXT("documentText", "文字文件内容"),
    EXTRACTED_TEXT("extractedText", "已提取的正文文字"),
    SUMMARY("summary", "来源摘要"),
    TITLE("title", "仅来源标题"),
    MEDIA_REFERENCE("mediaReference", "已校验的图片文件参考"),
    UNAVAILABLE("unavailable", "未取得可用内容");

    /** 稳定协议值。 */
    @JsonValue private final String value;
    /** 中文范围说明。 */
    private final String desc;
}
