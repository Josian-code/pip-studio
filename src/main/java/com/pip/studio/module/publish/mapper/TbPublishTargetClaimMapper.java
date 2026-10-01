package com.pip.studio.module.publish.mapper;

import com.pip.studio.module.publish.entity.TbPublishTargetClaim;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 普通最终确认及历史效果核对共用占用持久化边界，无独立占用 HTTP 入口。 */
@Mapper
public interface TbPublishTargetClaimMapper {
    /** 管理只读核验使用一致快照，不获取写锁或改变占用。 */
    TbPublishTargetClaim findById(@Param("workspaceId") Long workspaceId, @Param("id") Long id);
    /** 按明确占用 ID 锁定 Claim，执行阶段用于复核代次和所有权。 */
    TbPublishTargetClaim lockById(@Param("workspaceId") Long workspaceId, @Param("id") Long id);
    /** 记录已确认的外部效果，并绑定回执证据。 */
    int markEffectRecorded(@Param("workspaceId") Long workspaceId, @Param("id") Long id,
            @Param("claimVersion") Long claimVersion, @Param("receiptId") Long receiptId);
    /** 确认外部未产生效果后释放当前占用。 */
    int releaseClaim(@Param("workspaceId") Long workspaceId, @Param("id") Long id,
            @Param("claimVersion") Long claimVersion);
    /** 外部结果未知时冻结占用，禁止普通重试覆盖可能的外部效果。 */
    int markUnknown(@Param("workspaceId") Long workspaceId, @Param("id") Long id,
            @Param("claimVersion") Long claimVersion, @Param("receiptId") Long receiptId);
    /** 人工核对 unknown 后记录当前结论；只允许同一代次的一次状态转换。 */
    int reconcileUnknown(@Param("workspaceId") Long workspaceId, @Param("id") Long id,
            @Param("claimVersion") Long claimVersion, @Param("nextStatus") String nextStatus,
            @Param("receiptId") Long receiptId, @Param("operatorUserId") Long operatorUserId);
    /** 在 PostgreSQL 事务锁内串行化同一空间、分发身份和平台的占用确认。 */
    void lockIdentity(@Param("workspaceId") Long workspaceId,
            @Param("distributionIdentity") Long distributionIdentity, @Param("platformKey") String platformKey);
    /** 事务内读取该唯一占用行。 */
    TbPublishTargetClaim lockIdentityRow(@Param("workspaceId") Long workspaceId,
            @Param("distributionIdentity") Long distributionIdentity, @Param("platformKey") String platformKey);
    /** 插入首次占用事实；永久唯一键冲突返回 0，不中止事务。 */
    int insertClaim(TbPublishTargetClaim row);
    /** 受控历史效果核对将已释放行转换为不可发送的历史占用，并递增代次。 */
    int recordLegacyEffect(@Param("workspaceId") Long workspaceId, @Param("id") Long id,
            @Param("expectedVersion") Long expectedVersion, @Param("expectedClaimVersion") Long expectedClaimVersion,
            @Param("accountId") Long accountId, @Param("resolutionId") Long resolutionId,
            @Param("operatorUserId") Long operatorUserId);
    /** 受控复用 released 占用并递增占用代次。 */
    int reuseClaim(@Param("id") Long id, @Param("workspaceId") Long workspaceId,
            @Param("expectedVersion") Long expectedVersion, @Param("platformAccountId") Long platformAccountId,
            @Param("identityVersion") Integer identityVersion, @Param("ownerPlanTargetId") Long ownerPlanTargetId,
            @Param("claimVersion") Long claimVersion, @Param("operatorUserId") Long operatorUserId);
    /** 有界查询包含软删除行；删除不能隐藏占用或释放平台资格。 */
    List<TbPublishTargetClaim> findForPlatforms(@Param("workspaceId") Long workspaceId,
            @Param("distributionIdentity") Long distributionIdentity, @Param("platformKeys") List<String> platformKeys);
}
