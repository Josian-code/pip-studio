package com.pip.studio.module.material.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.material.model.dto.MaterialSourceParseRequest;
import com.pip.studio.module.material.model.dto.MaterialSourceParseResult;
import org.apache.poi.extractor.ExtractorFactory;
import org.apache.poi.extractor.POITextExtractor;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.List;
import java.util.Set;

/**
 * 现代 Office 文档读取器，使用 POI 的受控文本提取器，不执行宏和外部链接。
 */
@Component
public class OfficeMaterialSourceParser implements MaterialSourceParser {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final Set<String> TYPES = Set.of(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation");
    private static final int MAX_TEXT_CHARS = 1_000_000;

    @Override
    public boolean supports(MaterialSourceParseRequest request) {
        return TYPES.contains(request.detectedType());
    }

    @Override
    public MaterialSourceParseResult parse(MaterialSourceParseRequest request) {
        try (POITextExtractor extractor = ExtractorFactory.createExtractor(request.file().toFile())) {
            String text = limit(extractor.getText());
            ObjectNode metadata = OBJECT_MAPPER.createObjectNode();
            metadata.put("format", format(request.detectedType()));
            metadata.put("macrosExecuted", false);
            metadata.put("externalLinksFetched", false);
            metadata.put("hasText", !text.isBlank());
            return new MaterialSourceParseResult("apache-poi-v1", request.detectedType(),
                    text.isBlank() ? "empty" : "ready", text, metadata.toString(),
                    null, null, null, null, "", text.isBlank()
                    ? List.of("Office 文件未提取到文字，表格或图片中的视觉内容未自动理解。")
                    : List.of());
        } catch (IOException | RuntimeException exception) {
            throw new BusinessException(Code.MATERIAL_SOURCE_UNSUPPORTED, exception);
        }
    }

    private String format(String contentType) {
        if (contentType.contains("wordprocessing")) {
            return "docx";
        }
        if (contentType.contains("spreadsheet")) {
            return "xlsx";
        }
        return "pptx";
    }

    private String limit(String value) {
        String text = value == null ? "" : value.strip();
        return text.length() <= MAX_TEXT_CHARS ? text : text.substring(0, MAX_TEXT_CHARS);
    }
}
