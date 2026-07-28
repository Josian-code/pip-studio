package com.pip.studio.module.content.model.vo;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.module.inspiration.model.vo.HotspotPaginationVO;
import com.pip.studio.module.user.model.vo.UserShellAccountVO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 贴图创建页上下文响应。
 */
@Value
@Builder
@Schema(name = "StickerPostContextVO", description = "贴图创建页上下文响应")
public class StickerPostContextVO {

    Boolean ok;
    UserShellAccountVO account;
    StickerPostDefaultsVO stickerDefaults;
    JsonNode hotspots;
    String prefillHotspotId;
    JsonNode hotspotChannels;
    HotspotPaginationVO hotspotPagination;
}
