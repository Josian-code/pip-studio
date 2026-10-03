package com.pip.studio.module.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.user.entity.TbUser;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 用户表 Mapper，提供用户数据访问能力。
 */
@Mapper
public interface TbUserMapper extends BaseMapper<TbUser> {
    /** 仅供授权维护读取对象身份；包含停用/删除行，以便撤销残留职责。 */
    TbUser selectPermissionSubject(@org.apache.ibatis.annotations.Param("userId") Long userId,
            @org.apache.ibatis.annotations.Param("lock") boolean lock);
    /** 管理授权检查专用最小身份读取，不返回密码/联系方式；可在写事务内锁定用户状态。 */
    TbUser selectActiveAccessIdentity(@Param("userId") Long userId, @Param("lock") boolean lock);
}
