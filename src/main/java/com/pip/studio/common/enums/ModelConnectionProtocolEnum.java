package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import com.fasterxml.jackson.annotation.JsonCreator;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 当前 external 已有的模型协议；不是任意供应商名称或模型能力保证。 */
@Getter
@RequiredArgsConstructor
public enum ModelConnectionProtocolEnum {
    TEXT_OPENAI("text.openai", "OpenAI 兼容文本协议", "openai", false, false),
    TEXT_ANTHROPIC("text.anthropic", "Anthropic 文本协议", "anthropic", false, false),
    IMAGE_OPENAI("image.openai", "OpenAI 图片协议", "openai", true, false),
    IMAGE_DOUBAO("image.doubao", "豆包图片协议", "doubao", true, false),
    IMAGE_GEMINI("image.gemini", "Gemini 图片协议", "gemini", true, false),
    IMAGE_DASHSCOPE("image.dashscope", "通义图片协议", "dashscope", true, false),
    IMAGE_MINIMAX("image.minimax", "MiniMax 图片协议", "minimax", true, false),
    IMAGE_REPLICATE("image.replicate", "Replicate 图片协议", "replicate", true, false),
    IMAGE_AZURE_OPENAI("image.azure_openai", "Azure OpenAI 图片协议", "azure_openai", true, false),
    IMAGE_OPENROUTER("image.openrouter", "OpenRouter 图片协议", "openrouter", true, false),
    IMAGE_JIMENG("image.jimeng", "即梦图片协议", "jimeng", true, true);

    /** 稳定协议标识，后续新增协议需实际实现。 */
    @JsonValue private final String value;
    /** 中文协议说明。 */
    private final String desc;
    /** 现有协议客户端使用的供应商路由标识。 */
    private final String provider;
    /** 是否图片生成协议。 */
    private final boolean image;
    /** 是否同时需要 API Secret。 */
    private final boolean secretRequired;

    /** JSON 只接受已实现协议的稳定标识。 */
    @JsonCreator
    public static ModelConnectionProtocolEnum fromValue(String raw) {
        for (var protocol : values()) {
            if (protocol.value.equals(raw)) {
                return protocol;
            }
        }
        throw new IllegalArgumentException("模型协议必须使用约定的字符串值");
    }
}
