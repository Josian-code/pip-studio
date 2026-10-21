package com.pip.studio.module.account.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.pip.studio.module.account.entity.TbPlatformAccount;
import com.pip.studio.module.account.model.dto.PlatformAccountSearchDTO;
import com.pip.studio.module.account.model.dto.WorkspacePlatformSummaryDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;

/**
 * 平台账号表 Mapper。
 */
@Mapper
public interface TbPlatformAccountMapper extends BaseMapper<TbPlatformAccount> {

    /** 按真实空间锁定有效账号，账号记录、身份和画像写入使用同一个行锁。 */
    TbPlatformAccount lockAccount(@Param("workspaceId") Long workspaceId, @Param("accountId") Long accountId,
                                  @Param("accountStatus") String accountStatus);
    /** 先按固定顺序锁空间当前账号，再修改共享默认；不代表成员个人选择。 */
    List<Long> lockWorkspaceAccountIds(@Param("workspaceId") Long workspaceId);
    Long findWorkspaceDefault(@Param("workspaceId") Long workspaceId);

    int saveWorkspaceDefault(@Param("workspaceId") Long workspaceId, @Param("accountId") Long accountId,
                             @Param("operatorUserId") Long operatorUserId);

    int retireAccount(@Param("workspaceId") Long workspaceId, @Param("accountId") Long accountId,
                       @Param("operatorUserId") Long operatorUserId);

    /** 按空间与画像条件物理分页；画像条件使用 EXISTS，不因历史重复行放大账号结果。 */
    IPage<TbPlatformAccount> selectAccountPage(IPage<TbPlatformAccount> page,
                                             @Param("workspaceId") Long workspaceId,
                                             @Param("filter") PlatformAccountSearchDTO filter,
                                             @Param("accountStatus") String accountStatus);

    /** 按画像相关性有界召回账号；完整主题在定稿中的出现参与排序，发布 Owner 另行复核资格。 */
    List<TbPlatformAccount> selectRecommendationCandidates(@Param("workspaceId") Long workspaceId,
            @Param("contentType") String contentType, @Param("patterns") List<String> patterns,
            @Param("audiencePatterns") List<String> audiencePatterns,
            @Param("stylePatterns") List<String> stylePatterns,
            @Param("contentText") String contentText,
            @Param("limit") int limit);

    /** 物理分页聚合本空间平台；缺失或停用目录的历史账号仍可查询，不恢复其能力。 */
    IPage<WorkspacePlatformSummaryDTO> selectWorkspacePlatformPage(IPage<WorkspacePlatformSummaryDTO> page,
                                                                  @Param("workspaceId") Long workspaceId,
                                                                  @Param("platformKey") String platformKey,
                                                                  @Param("queryPattern") String queryPattern,
                                                                  @Param("onlyMine") boolean onlyMine,
                                                                  @Param("platformStatus") String platformStatus,
                                                                  @Param("accountStatus") String accountStatus);
}
