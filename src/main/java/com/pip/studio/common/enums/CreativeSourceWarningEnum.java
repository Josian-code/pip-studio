package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 读取限制和缺口；任何警告均不构成输出形式白名单。 */
@Getter
@RequiredArgsConstructor
public enum CreativeSourceWarningEnum {
    EXCERPT_ONLY("excerptOnly", "仅保留本次有界文字摘录"),
    COMPLETENESS_UNVERIFIED("completenessUnverified", "未验证原始来源的全文完整性"),
    VISUAL_NOT_INTERPRETED("visualNotInterpreted", "图片尚未进行视觉理解或文字识别"),
    MEDIA_NOT_READ("mediaNotRead", "仅使用现有文字，未读取来源媒体或生成转写"),
    RIGHTS_UNVERIFIED("rightsUnverified", "来源可读不代表原文或媒体已获使用许可"),
    UNSUPPORTED_FORMAT("unsupportedFormat", "该文件格式尚未接入读取能力"),
    TOO_LARGE("tooLarge", "资料超过读取上限，请减小文件或图片尺寸后重试"),
    UNREADABLE("unreadable", "来源读取失败，请补充文字或更换资料"),
    URL_BLOCKED("urlBlocked", "链接不符合安全读取条件"),
    EMPTY("empty", "未取得可用文字或图片");

    /** 稳定协议值。 */
    @JsonValue private final String value;
    /** 用户可见说明。 */
    private final String desc;
}
