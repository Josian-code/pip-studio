package com.pip.studio.module.content.model.dto;

import com.pip.studio.module.content.model.vo.ContentBodyVO;
import com.pip.studio.module.content.model.vo.ContentItemVO;
import com.pip.studio.module.content.model.vo.ContentRelationVO;
import com.pip.studio.module.content.model.vo.PlatformContentVariantVO;
import com.pip.studio.module.material.model.dto.MediaAssetRefDTO;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 内容资产详情内部传输对象。
 */
@Value
@Builder
public class ContentDetail {

    ContentItemVO item;

    ContentBodyVO primaryBody;

    List<ContentBodyVO> bodies;

    List<PlatformContentVariantVO> variants;

    List<MediaAssetRefDTO> mediaAssets;

    List<ContentRelationVO> outgoingRelations;

    List<ContentRelationVO> incomingRelations;
}
