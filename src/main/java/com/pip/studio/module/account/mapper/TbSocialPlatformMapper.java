package com.pip.studio.module.account.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.pip.studio.module.account.entity.TbSocialPlatform;
import com.pip.studio.module.account.model.dto.SocialPlatformCatalogRowDTO;
import com.pip.studio.module.account.model.dto.SocialPlatformAlertDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 全局发布平台目录持久化入口。 */
@Mapper
public interface TbSocialPlatformMapper extends BaseMapper<TbSocialPlatform> {
    /** 数据库聚合分页平台目录，不把跨租户统计加载到 Java 内存。 */
    Page<SocialPlatformCatalogRowDTO> selectCatalogPage(
            Page<SocialPlatformCatalogRowDTO> page,
            @Param("query") String query,
            @Param("status") String status,
            @Param("catalogStage") String catalogStage,
            @Param("contentType") String contentType,
            @Param("deliveryMode") String deliveryMode,
            @Param("verificationStatus") String verificationStatus);

    /** 导入检查期间锁定目录身份/开关与 CAS，不覆盖当前生效配置。 */
    TbSocialPlatform lockByPlatformKey(@Param("platformKey") String platformKey);

    /** 按平台聚合可解释的脱敏告警，不返回账号、正文和凭据。 */
    java.util.List<SocialPlatformAlertDTO> selectAlertSummary(@Param("platformKey") String platformKey);
}
