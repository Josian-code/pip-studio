package com.pip.studio.module.material.model.dto;

import java.util.List;

/**
 * 资料解析结果。所有字段都只描述本次实际读取到的字节，不代表版权、事实或模型理解。
 *
 * @param parserKey          解析器标识
 * @param detectedType       服务端检测到的真实 MIME
 * @param parseStatus        ready、empty、metadataOnly、unsupported、unavailable
 * @param text               实际提取出的有界文本
 * @param metadataJson       结构化媒体或文档元数据
 * @param pageCount          文档页数
 * @param widthPx            媒体宽度
 * @param heightPx           媒体高度
 * @param durationMs         音视频时长，单位毫秒
 * @param transcriptProvider 文本解析提供方；不可用时为空
 * @param warnings           解析过程中的事实边界提示
 */
public record MaterialSourceParseResult(
        String parserKey,
        String detectedType,
        String parseStatus,
        String text,
        String metadataJson,
        Integer pageCount,
        Integer widthPx,
        Integer heightPx,
        Long durationMs,
        String transcriptProvider,
        List<String> warnings
) {
    public MaterialSourceParseResult {
        parserKey = value(parserKey);
        detectedType = value(detectedType);
        parseStatus = value(parseStatus);
        text = value(text);
        metadataJson = metadataJson == null || metadataJson.isBlank() ? "{}" : metadataJson;
        transcriptProvider = value(transcriptProvider);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }

    public static MaterialSourceParseResult unsupported(String detectedType, String warning) {
        return new MaterialSourceParseResult("none", detectedType, "unsupported", "", "{}",
                null, null, null, null, "", warning == null ? List.of() : List.of(warning));
    }

    private static String value(String value) {
        return value == null ? "" : value;
    }
}
