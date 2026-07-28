package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 贴图文案生成响应。
 */
@Value
@Builder
@Schema(name = "StickerPostCopyResultVO", description = "贴图文案生成响应")
public class StickerPostCopyResultVO {

    Boolean ok;
    List<String> titleCandidates;
    String textPrompt;
    String caption;
    Boolean usedModel;
    String message;
}
