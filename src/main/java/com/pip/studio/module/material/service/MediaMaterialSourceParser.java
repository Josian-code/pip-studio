package com.pip.studio.module.material.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.module.material.model.dto.MaterialSourceParseRequest;
import com.pip.studio.module.material.model.dto.MaterialSourceParseResult;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 音视频资料读取器：默认读取容器元数据，转写必须由显式请求和受控提供方共同满足。
 */
@Component
public class MediaMaterialSourceParser implements MaterialSourceParser {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private final MaterialMediaMetadataService metadataService;
    private final MaterialMediaTranscriptService transcriptService;

    public MediaMaterialSourceParser(
            MaterialMediaMetadataService metadataService,
            MaterialMediaTranscriptService transcriptService
    ) {
        this.metadataService = metadataService;
        this.transcriptService = transcriptService;
    }

    @Override
    public boolean supports(MaterialSourceParseRequest request) {
        return request.detectedType().startsWith("audio/")
                || request.detectedType().startsWith("video/");
    }

    @Override
    public MaterialSourceParseResult parse(MaterialSourceParseRequest request) {
        MaterialSourceParseResult metadata = metadataService.probe(
                request.file(), request.detectedType(), request.sizeBytes());
        if (!request.requestTranscript()) {
            return withWarning(metadata, "音视频正文未转写；当前结果仅包含容器元数据。");
        }
        MaterialMediaTranscriptService.TranscriptResult transcript = transcriptService.transcribe(
                request.file(), request.detectedType());
        if (!transcript.available() || transcript.text().isBlank()) {
            return withWarning(metadata, "未取得音视频转写文字，不把标题、文件名或元数据当成正文。");
        }
        ObjectNode payload = parseObject(metadata.metadataJson());
        payload.put("transcriptAvailable", true);
        payload.put("transcriptProvider", transcript.provider());
        return new MaterialSourceParseResult(
                "media-metadata-transcript-v1",
                metadata.detectedType(),
                "ready",
                transcript.text(),
                payload.toString(),
                metadata.pageCount(),
                metadata.widthPx(),
                metadata.heightPx(),
                metadata.durationMs(),
                transcript.provider(),
                List.of()
        );
    }

    private MaterialSourceParseResult withWarning(MaterialSourceParseResult source, String warning) {
        List<String> warnings = new ArrayList<>(source.warnings());
        warnings.add(warning);
        return new MaterialSourceParseResult(
                source.parserKey(),
                source.detectedType(),
                source.parseStatus(),
                source.text(),
                source.metadataJson(),
                source.pageCount(),
                source.widthPx(),
                source.heightPx(),
                source.durationMs(),
                source.transcriptProvider(),
                warnings
        );
    }

    private ObjectNode parseObject(String value) {
        try {
            var node = OBJECT_MAPPER.readTree(value);
            return node != null && node.isObject() ? (ObjectNode) node : OBJECT_MAPPER.createObjectNode();
        } catch (Exception ignored) {
            return OBJECT_MAPPER.createObjectNode();
        }
    }
}
