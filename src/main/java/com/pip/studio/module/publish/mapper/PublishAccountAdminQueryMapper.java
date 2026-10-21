package com.pip.studio.module.publish.mapper;

import com.pip.studio.module.publish.model.dto.PublishAccountRecordDTO;
import com.pip.studio.module.publish.model.dto.PublishAccountRefDTO;
import com.pip.studio.module.publish.model.dto.PublishManagementStatisticsRowDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/** publish Owner 的后台只读事实查询；所有账号定位同时约束空间及账号，SQL 在数据库内分页/聚合。 */
@Mapper
public interface PublishAccountAdminQueryMapper {
    /** 一次聚合本页平台键，返回跨空间脱敏计数，不逐个平台发起查询。 */
    List<PublishManagementStatisticsRowDTO> selectPlatformStatistics(@Param("platformKeys") List<String> platformKeys);

    /** 一次聚合本页账号的精确空间/账号对，不能把账号列表拆成两个独立 IN 集合。 */
    List<PublishManagementStatisticsRowDTO> selectAccountStatistics(
            @Param("accounts") List<PublishAccountRefDTO> accounts);

    /** 统计指定空间和账号的真实发布包，不读取正文或历史文章发布标志。 */
    long countAccountPackages(@Param("workspaceId") Long workspaceId, @Param("accountId") Long accountId);

    /** 先对包执行物理分页，再解析本页包的最新实际尝试和正式回执。 */
    List<PublishAccountRecordDTO> selectAccountPackagePage(
            @Param("workspaceId") Long workspaceId, @Param("accountId") Long accountId,
            @Param("offset") long offset, @Param("limit") int limit);

    /** 统计指定空间和账号的实际尝试，保留重试历史。 */
    long countAccountAttempts(@Param("workspaceId") Long workspaceId, @Param("accountId") Long accountId);

    /** 对实际尝试执行数据库分页；历史尝试按其冻结版本解释，不替换成最新包版本。 */
    List<PublishAccountRecordDTO> selectAccountAttemptPage(
            @Param("workspaceId") Long workspaceId, @Param("accountId") Long accountId,
            @Param("offset") long offset, @Param("limit") int limit);
}
