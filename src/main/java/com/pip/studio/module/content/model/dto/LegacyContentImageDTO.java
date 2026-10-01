package com.pip.studio.module.content.model.dto;

/** 正文插图或图片组原载荷顺序，不能用素材登记时间推断；不可归档条目保留位置及原因。 */
public record LegacyContentImageDTO(int position, Long assetId, String sourceHash, String fileName, String issue,
                                   /** 仅在内容与素材 Owner 内流转，VO 不输出对象路径。 */
                                   String sourceReference) {
}
