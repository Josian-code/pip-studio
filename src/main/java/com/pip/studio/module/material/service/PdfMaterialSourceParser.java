package com.pip.studio.module.material.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.material.model.dto.MaterialSourceParseRequest;
import com.pip.studio.module.material.model.dto.MaterialSourceParseResult;
import org.apache.pdfbox.io.MemoryUsageSetting;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.List;

/**
 * PDF 正文读取器。只提取 PDF 自带文字，不把扫描图片伪装成已 OCR。
 */
@Component
public class PdfMaterialSourceParser implements MaterialSourceParser {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final int MAX_PAGES = 1000;
    private static final int MAX_TEXT_CHARS = 1_000_000;

    @Override
    public boolean supports(MaterialSourceParseRequest request) {
        return "application/pdf".equals(request.detectedType());
    }

    @Override
    public MaterialSourceParseResult parse(MaterialSourceParseRequest request) {
        try (PDDocument document = PDDocument.load(
                request.file().toFile(), MemoryUsageSetting.setupTempFileOnly())) {
            if (document.isEncrypted()) {
                throw new BusinessException(Code.MATERIAL_SOURCE_UNSUPPORTED, "加密 PDF 不能在未确认密码的情况下读取");
            }
            int pages = document.getNumberOfPages();
            if (pages > MAX_PAGES) {
                throw new BusinessException(Code.CREATIVE_SOURCE_LIMIT_EXCEEDED, "PDF 页数超过单次读取上限");
            }
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            String text = limit(stripper.getText(document));
            ObjectNode metadata = OBJECT_MAPPER.createObjectNode();
            metadata.put("pageCount", pages);
            metadata.put("encrypted", false);
            metadata.put("hasText", !text.isBlank());
            return new MaterialSourceParseResult("pdfbox-v1", request.detectedType(),
                    text.isBlank() ? "empty" : "ready", text, metadata.toString(), pages,
                    null, null, null, "", text.isBlank()
                    ? List.of("PDF 未提取到文字；扫描页需要单独的 OCR 能力。")
                    : List.of());
        } catch (BusinessException exception) {
            throw exception;
        } catch (IOException | RuntimeException exception) {
            throw new BusinessException(Code.MATERIAL_SOURCE_UNSUPPORTED, exception);
        }
    }

    private String limit(String value) {
        String text = value == null ? "" : value.strip();
        return text.length() <= MAX_TEXT_CHARS ? text : text.substring(0, MAX_TEXT_CHARS);
    }
}
