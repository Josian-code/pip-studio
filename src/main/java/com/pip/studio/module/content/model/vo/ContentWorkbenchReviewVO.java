package com.pip.studio.module.content.model.vo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;

/** 原诊断结果与可审阅的中立候选；返回结果不代表已替换当前稿。 */
public record ContentWorkbenchReviewVO(
        @JsonSerialize(using = ToStringSerializer.class) Long workspaceId,
        @JsonSerialize(using = ToStringSerializer.class) Long commandId,
        @JsonSerialize(using = ToStringSerializer.class) Long jobId,
        String status, String operation,
        @JsonSerialize(using = ToStringSerializer.class) Long contentItemId,
        @JsonSerialize(using = ToStringSerializer.class) Long contentBodyId,
        @JsonSerialize(using = ToStringSerializer.class) Long itemVersion,
        @JsonSerialize(using = ToStringSerializer.class) Long bodyVersion,
        String bodyHash, String aiTasteMode, String reduceAiTier,
        JsonNode quality, ContentDocumentVO document,
        @JsonSerialize(using = ToStringSerializer.class) Long candidateBodyId,
        String candidateBodyHash, String errorMessage) { }
