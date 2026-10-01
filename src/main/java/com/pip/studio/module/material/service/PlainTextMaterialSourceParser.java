package com.pip.studio.module.material.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.material.model.dto.MaterialSourceParseRequest;
import com.pip.studio.module.material.model.dto.MaterialSourceParseResult;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Set;

/**
 * UTF-8 纯文字资料读取器。
 */
@Component
public class PlainTextMaterialSourceParser implements MaterialSourceParser {

    private static final Set<String> TYPES = Set.of(
            "text/plain", "text/markdown", "text/csv", "text/vtt", "application/x-subrip");
    private static final int MAX_TEXT_BYTES = 1_000_000;

    @Override
    public boolean supports(MaterialSourceParseRequest request) {
        return TYPES.contains(request.detectedType());
    }

    @Override
    public MaterialSourceParseResult parse(MaterialSourceParseRequest request) {
        if (request.sizeBytes() <= 0 || request.sizeBytes() > MAX_TEXT_BYTES) {
            throw new BusinessException(Code.CREATIVE_SOURCE_LIMIT_EXCEEDED);
        }
        try {
            byte[] bytes = Files.readAllBytes(request.file());
            if (bytes.length != request.sizeBytes() || bytes.length > MAX_TEXT_BYTES) {
                throw new BusinessException(Code.CREATIVE_SOURCE_LIMIT_EXCEEDED);
            }
            String text = decode(bytes);
            return new MaterialSourceParseResult("plain-text-v1", request.detectedType(),
                    text.isBlank() ? "empty" : "ready", text, "{\"encoding\":\"UTF-8\"}",
                    null, null, null, null, "", List.of());
        } catch (IOException exception) {
            throw new BusinessException(Code.OBJECT_STORAGE_READ_FAILED, exception);
        }
    }

    private String decode(byte[] bytes) {
        try {
            String text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
            if (text.startsWith("\uFEFF")) {
                text = text.substring(1);
            }
            if (text.codePoints().anyMatch(value -> Character.isISOControl(value)
                    && value != '\n' && value != '\r' && value != '\t')) {
                throw new BusinessException(Code.MATERIAL_SOURCE_UNSUPPORTED);
            }
            return text;
        } catch (CharacterCodingException exception) {
            throw new BusinessException(Code.MATERIAL_SOURCE_UNSUPPORTED, exception);
        }
    }
}
