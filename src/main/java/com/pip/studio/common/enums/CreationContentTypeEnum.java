package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 作品形式，与来源类型和平台场景独立；枚举存在不代表已实现生成能力。
 */
@Getter
@RequiredArgsConstructor
public enum CreationContentTypeEnum {
    ARTICLE("article", "图文"),
    IMAGE("image", "图片"),
    VIDEO("video", "视频"),
    AUDIO("audio", "音频");

    /** API 与持久化协议值。 */
    @JsonValue
    private final String value;
    /** 用户可见中文名称。 */
    private final String desc;

    /** 仅接受稳定字符串协议值，拒绝数字序号和其他隐式转换。 */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static CreationContentTypeEnum fromJson(JsonNode node) {
        if (node != null && node.isTextual()) {
            for (var value : values()) {
                if (value.value.equals(node.textValue())) {
                    return value;
                }
            }
        }
        throw new IllegalArgumentException("内容形式必须使用约定的字符串值");
    }
}
