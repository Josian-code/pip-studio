package com.pip.studio.module.agent.model.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pip.studio.module.content.model.dto.ContentEditSelectionDTO;
import com.pip.studio.module.content.model.dto.ContentEditTextRangeDTO;
import java.util.List;

/** 为继续改稿保留原选区及精确基线，业务 ID 和版本在浏览器始终按十进制字符串传递。 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AssistantSelectionVO(String contentItemId, String contentBodyId, String expectedItemVersion,
        String expectedBodyVersion, String expectedBodyHash, List<Integer> path, Integer startOffset, Integer endOffset,
        String selectedText, Integer selectionVersion, ContentEditTextRangeDTO range) {
    public static AssistantSelectionVO from(ContentEditSelectionDTO s) {
        return new AssistantSelectionVO(s.contentItemId().toString(), s.contentBodyId().toString(),
                s.expectedItemVersion().toString(), s.expectedBodyVersion().toString(), s.expectedBodyHash(),
                s.path(), s.startOffset(), s.endOffset(), s.selectedText(), s.selectionVersion(), s.range());
    }
}
