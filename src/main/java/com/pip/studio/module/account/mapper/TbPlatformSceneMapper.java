package com.pip.studio.module.account.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.account.entity.TbPlatformScene;
import com.pip.studio.module.account.model.dto.PlatformContentTypeDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;

/** 平台场景持久化入口。 */
@Mapper
public interface TbPlatformSceneMapper extends BaseMapper<TbPlatformScene> {
    /** 对当前有界平台页去重查询实际场景声明的形式，包括停用场景，不推导有效发送能力。 */
    List<PlatformContentTypeDTO> selectRegisteredContentTypes(@Param("platformKeys") List<String> platformKeys);

    /** 数据库分页前按可选形式过滤，自动 count 与记录共用条件及稳定场景键排序。 */
    com.baomidou.mybatisplus.core.metadata.IPage<TbPlatformScene> selectFilteredPage(
            com.baomidou.mybatisplus.extension.plugins.pagination.Page<TbPlatformScene> page,
            @Param("platformKey") String platformKey, @Param("contentType") String contentType);

    /** 分配规则版本前锁定唯一场景行，不在 Java 使用无锁 MAX+1。 */
    TbPlatformScene lockBySceneKey(@Param("sceneKey") String sceneKey);

    /** 外部动作检查事务共享锁住场景，令灰度撤销在检查落库后才能提交。 */
    Long lockForEffect(@Param("sceneKey") String sceneKey);

    /** 场景行锁内以原配置版本和原指针 CAS 切换灰度，不改变非受众的配置版本。 */
    int setCanaryPointer(@Param("sceneKey") String sceneKey, @Param("expectedVersion") Long expectedVersion,
            @Param("expectedPointer") Long expectedPointer, @Param("ruleBundleId") Long ruleBundleId,
            @Param("operatorId") Long operatorId);

    /** 在场景 CAS 和两个指针均匹配时切换正式生效规则，并清除灰度指针。 */
    int switchCurrentRule(@Param("sceneKey") String sceneKey, @Param("expectedVersion") Long expectedVersion,
            @Param("expectedCurrentRuleBundleId") Long expectedCurrentRuleBundleId,
            @Param("expectedCanaryRuleBundleId") Long expectedCanaryRuleBundleId,
            @Param("ruleBundleId") Long ruleBundleId, @Param("operatorId") Long operatorId);

    /** 有界查询同一平台/成品形式的已开放候选，用于唯一场景建议，不读取全目录。 */
    List<TbPlatformScene> selectCreationCandidates(@Param("platformKey") String platformKey,
            @Param("workspaceId") Long workspaceId, @Param("accountId") Long accountId,
            @Param("contentType") String contentType, @Param("presentationSubtype") String presentationSubtype,
            @Param("limit") int limit);
}
