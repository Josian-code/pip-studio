package com.pip.studio.module.material.model.vo;

import com.pip.studio.module.material.model.dto.MaterialSourceContentDTO;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * 资料解析接口响应，不返回对象存储 Key 或公开 URL。
 */
@Schema(name = "MaterialSourceParseVO", description = "工作空间资料解析结果")
public record MaterialSourceParseVO(
        @Schema(description = "素材 ID，直接上传时为空") Long assetId,
        @Schema(description = "原始文件名") String fileName,
        @Schema(description = "服务端检测到的实际 MIME") String detectedContentType,
        @Schema(description = "解析器标识") String parserKey,
        @Schema(description = "解析状态：ready、empty、metadataOnly、unsupported、unavailable") String parseStatus,
        @Schema(description = "有界提取文本，不代表全文或事实核验") String text,
        @Schema(description = "结构化元数据 JSON") String metadataJson,
        @Schema(description = "文档页数") Integer pageCount,
        @Schema(description = "宽度，单位像素") Integer widthPx,
        @Schema(description = "高度，单位像素") Integer heightPx,
        @Schema(description = "时长，单位毫秒") Long durationMs,
        @Schema(description = "文本提取提供方") String transcriptProvider,
        @Schema(description = "来源摘要 SHA-256") String checksum,
        @Schema(description = "实际读取范围") String readableScope,
        @Schema(description = "解析边界提示") List<String> warnings,
        @Schema(description = "来源字节已完成服务端核验") boolean sourceVerified
) {
    public static MaterialSourceParseVO from(MaterialSourceContentDTO source) {
        return new MaterialSourceParseVO(
                source.assetId(),
                source.fileName(),
                source.detectedContentType(),
                source.parserKey(),
                source.parseStatus(),
                source.text(),
                source.metadataJson(),
                source.pageCount(),
                source.widthPx(),
                source.heightPx(),
                source.durationMs(),
                source.transcriptProvider(),
                source.checksum(),
                source.scope().getValue(),
                source.warnings(),
                source.sourceVerified()
        );
    }
}
