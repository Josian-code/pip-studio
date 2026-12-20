package com.pip.studio.module.content.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.content.entity.TbContentItem;
import com.pip.studio.module.content.model.dto.ContentCreationOriginDTO;
import com.pip.studio.module.content.model.dto.CreativeRecordSummaryDTO;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 内容资产表 Mapper。
 */
@Mapper
public interface TbContentItemMapper extends BaseMapper<TbContentItem> {
    /** 从执行 Owner 给出的有界引用读取仍存在的作品，禁止扫描或跨模块联表。 */
    List<CreativeRecordSummaryDTO> listCreativeRecordsByIds(@Param("workspaceId") Long workspaceId,
            @Param("schemaVersion") int schemaVersion, @Param("itemIds") List<Long> itemIds, @Param("labelLimit") int labelLimit);
    /** 锁内软删除中立作品头，保留正文版本、素材及发布引用。 */
    int deleteCreativeRecord(@Param("workspaceId") Long workspaceId, @Param("contentItemId") Long contentItemId,
            @Param("operatorUserId") Long operatorUserId);
    /** 从明确正文关联的不可变输入读取创作分类，不读可变 Brief 头。 */
    List<ContentCreationOriginDTO> selectCreationOrigins(
            @Param("workspaceId") Long workspaceId, @Param("bodyIds") List<Long> bodyIds);

    /** 按旧文章关联查询至多两条历史作品，保留重复关联的歧义证据。 */
    List<Long> findLegacyArticleContentItemIds(@Param("workspaceId") Long workspaceId,
            @Param("articleId") String articleId);

    /** 在原操作者和账号范围内寻找至多两个旧贴图规划作品，重复关联不作猜测。 */
    List<Long> findLegacyStickerPlanContentItemIds(@Param("workspaceId") Long workspaceId,
            @Param("operatorId") Long operatorId, @Param("accountId") Long accountId,
            @Param("commandId") Long commandId);

    /** 首页和助手共用已保存作品的轻量目录，不回显已删除的创作条件。 */
    List<TbContentItem> recentWorkHeads(@Param("workspaceId") Long workspaceId,
            @Param("schemaVersion") int schemaVersion, @Param("workingOnly") boolean workingOnly,
            @Param("start") LocalDateTime start, @Param("end") LocalDateTime end, @Param("limit") int limit);

    /** 只列中立作品，每个复制作品单独保留，不读取正文或推断生成/发布状态。 */
    List<CreativeRecordSummaryDTO> listCreativeRecords(@Param("workspaceId") Long workspaceId,
            @Param("schemaVersion") int schemaVersion, @Param("beforeUpdatedAt") LocalDateTime beforeUpdatedAt,
            @Param("beforeRecordId") Long beforeRecordId, @Param("limit") int limit, @Param("labelLimit") int labelLimit);

    /** 作品头锁是正文版本号和指针更新的唯一分配入口。 */
    TbContentItem lockRevisionHead(@Param("workspaceId") Long workspaceId, @Param("contentItemId") Long contentItemId);

    /** 永久创建请求键冲突时不覆盖原作品。 */
    int insertRevisionIfAbsent(@Param("row") TbContentItem row);

    /** 只推进中立作品头，普通编辑不得改分发身份、来源归属或创建幂等键。 */
    int updateRevisionHead(@Param("row") TbContentItem row, @Param("expectedVersion") Long expectedVersion);
}
