package com.pip.studio.module.content.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.content.entity.TbCreativeBrief;
import com.pip.studio.module.content.model.dto.CreativeRecordSummaryDTO;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** Brief 持久化；创建冲突不覆盖另一请求，更新保留 CAS 与空间边界。 */
@Mapper
public interface TbCreativeBriefMapper extends BaseMapper<TbCreativeBrief> {
    /** 锁内软删除草稿头，保留不可变版本和来源证据。 */
    int deleteCreativeRecord(@Param("workspaceId") Long workspaceId, @Param("briefId") Long briefId,
            @Param("operatorUserId") Long operatorUserId);
    /** 时间与 ID 倒序物理分页，只投影有限意图摘要，不加载画像或完整输入。 */
    List<CreativeRecordSummaryDTO> listCreativeRecords(@Param("workspaceId") Long workspaceId,
            @Param("schemaVersion") int schemaVersion, @Param("beforeUpdatedAt") LocalDateTime beforeUpdatedAt,
            @Param("beforeRecordId") Long beforeRecordId, @Param("limit") int limit, @Param("labelLimit") int labelLimit);

    /** 短事务锁定草稿，保证来源提交时仍为原头版本。 */
    TbCreativeBrief lockDraft(@Param("workspaceId") Long workspaceId, @Param("briefId") Long briefId);
    /** 创建唯一意图头，重复创建返回 0，由 Owner 比对原始摘要。 */
    int insertIfAbsent(@Param("row") TbCreativeBrief row);

    /** 原子替换工作输入，旧版本或归档记录返回 0。 */
    int updateDraft(@Param("row") TbCreativeBrief row, @Param("expectedVersion") Long expectedVersion,
            @Param("editableStatus") String editableStatus);

    /** 只更新明确采用的来源引用和头 CAS，不刷新画像或改写正文输入。 */
    int adoptSourceSnapshot(@Param("workspaceId") Long workspaceId, @Param("briefId") Long briefId,
            @Param("snapshotId") Long snapshotId, @Param("operatorUserId") Long operatorUserId,
            @Param("expectedVersion") Long expectedVersion, @Param("editableStatus") String editableStatus);

    /** 在原头 CAS 下分配业务版本号，同时递增头 CAS；不改变输入、画像或来源采用。 */
    int advanceFrozenVersion(@Param("workspaceId") Long workspaceId, @Param("briefId") Long briefId,
            @Param("expectedVersion") Long expectedVersion, @Param("versionNo") Long versionNo,
            @Param("operatorUserId") Long operatorUserId, @Param("editableStatus") String editableStatus);
}
