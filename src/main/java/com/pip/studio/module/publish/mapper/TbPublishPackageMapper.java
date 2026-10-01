package com.pip.studio.module.publish.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.publish.entity.TbPublishPackage;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.Collection;
import java.util.List;
import com.pip.studio.module.publish.model.dto.LegacyPublishRecordRowDTO;
import com.pip.studio.module.publish.model.dto.LegacyPublishJobBindingDTO;

/**
 * 发布包表 Mapper。
 */
@Mapper
public interface TbPublishPackageMapper extends BaseMapper<TbPublishPackage> {
    /** 旧包、旧草稿或旧回执各自分页，保留逻辑删除事实，不查原始载荷。 */
    List<LegacyPublishRecordRowDTO> listLegacyRecords(@Param("workspaceId") Long workspaceId,
            @Param("recordKind") String recordKind, @Param("afterId") Long afterId, @Param("limit") int limit);
    /** 批量读取一页旧任务反向绑定的旧包，不以孤立输入引用代替真实绑定。 */
    List<LegacyPublishJobBindingDTO> findLegacyByJobIds(@Param("workspaceId") Long workspaceId,
            @Param("jobIds") Collection<Long> jobIds);
    /** 旧包只读定位；包括软删除事实，不能通过删除重新取得发送资格。 */
    TbPublishPackage findLegacyById(@Param("workspaceId") Long workspaceId, @Param("packageId") Long packageId);
    /** 旧包头加锁；调用方须先取得同一分发身份的平台事务锁。 */
    TbPublishPackage lockLegacyById(@Param("workspaceId") Long workspaceId, @Param("packageId") Long packageId);
    /** 有界存在性检查旧包及草稿/回执；排除包仅用于旧包自身复核。 */
    boolean hasLegacyDistributionHistory(@Param("workspaceId") Long workspaceId,
            @Param("contentItemId") Long contentItemId, @Param("platformKey") String platformKey,
            @Param("excludedPackageId") Long excludedPackageId);
    /** 包的旧尝试包括软删除和失败；失败不是外部无效果证据。 */
    boolean hasLegacyAttempt(@Param("workspaceId") Long workspaceId, @Param("packageId") Long packageId);
    /** 原子绑定一次旧 Job；不允许终态包或已绑定另一 Job 的包重新提交。 */
    int bindLegacyJob(@Param("workspaceId") Long workspaceId, @Param("packageId") Long packageId,
            @Param("jobId") Long jobId, @Param("operatorUserId") Long operatorUserId);
    /** 短事务提交一次性旧投递标记；回执丢失也不能重新进入外部副作用。 */
    int startLegacyDispatch(@Param("workspaceId") Long workspaceId, @Param("packageId") Long packageId,
            @Param("jobId") Long jobId, @Param("operatorUserId") Long operatorUserId);
    /** 包头当前版本 CAS；从不修改旧不可变版本。 */
    int advanceCurrentVersion(@Param("workspaceId") Long workspaceId, @Param("packageId") Long packageId,
            @Param("targetId") Long targetId, @Param("expectedCurrentVersionId") Long expectedCurrentVersionId,
            @Param("expectedVersionNo") Integer expectedVersionNo, @Param("nextVersionId") Long nextVersionId,
            @Param("nextPayloadJson") String nextPayloadJson, @Param("operatorUserId") Long operatorUserId);
}
