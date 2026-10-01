package com.pip.studio.module.account.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.account.entity.TbSocialPlatform;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 全局发布平台目录持久化入口。 */
@Mapper
public interface TbSocialPlatformMapper extends BaseMapper<TbSocialPlatform> {
    /** 导入检查期间锁定目录身份/开关与 CAS，不覆盖当前生效配置。 */
    TbSocialPlatform lockByPlatformKey(@Param("platformKey") String platformKey);
}
