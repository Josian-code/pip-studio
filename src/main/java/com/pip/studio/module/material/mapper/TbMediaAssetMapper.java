package com.pip.studio.module.material.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.material.entity.TbMediaAsset;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 媒体资产表 Mapper。
 */
@Mapper
public interface TbMediaAssetMapper extends BaseMapper<TbMediaAsset> {
    /** 原上传请求账本查询，包括逻辑删除行，防止同键复活。 */
    TbMediaAsset findImageIngest(@Param("workspaceId") Long workspaceId, @Param("operatorUserId") Long operatorUserId,
                               @Param("requestId") String requestId);

    /** 按原上传操作者读取确定性派生图片的幂等记录。 */
    TbMediaAsset findImageIngestByRequest(@Param("workspaceId") Long workspaceId,
                                          @Param("operatorUserId") Long operatorUserId,
                                          @Param("requestId") String requestId);

    /** 唯一上传键收敛不可变图片，冲突不覆盖原记录。 */
    int insertImmutableImageIfAbsent(@Param("row") TbMediaAsset row);

    /** 归档登记事务锁定同空间原素材，防止读取期间旧记录被更新或删除。 */
    TbMediaAsset lockLegacyImage(@Param("workspaceId") Long workspaceId, @Param("assetId") Long assetId);
}
