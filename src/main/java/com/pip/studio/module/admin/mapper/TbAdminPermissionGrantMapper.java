package com.pip.studio.module.admin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.admin.entity.TbAdminPermissionGrant;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/** 只查询有界已知权限；写事务内持有共享行锁，撤权与配置提交有明确先后。 */
@Mapper
public interface TbAdminPermissionGrantMapper extends BaseMapper<TbAdminPermissionGrant> {
    /** 指定用户的有限职责，包括逻辑删除行以识别不可覆盖的历史记录。 */
    List<TbAdminPermissionGrant> subjectGrants(@Param("subjectUserId") Long subjectUserId,
            @Param("permissionKeys") List<String> permissionKeys);

    /** 精确读取一项职责；不存在仍由永久唯一索引处理并发创建。 */
    TbAdminPermissionGrant lockGrant(@Param("subjectUserId") Long subjectUserId,
            @Param("permissionKey") String permissionKey);

    /** 新建明确职责；并发或逻辑删除冲突不复活旧行。 */
    int insertGrant(@Param("row") TbAdminPermissionGrant row);

    /** 按已冻结行与 CAS 变更状态，永久保留原授予记录。 */
    int changeGrant(@Param("row") TbAdminPermissionGrant row, @Param("expectedVersion") Long expectedVersion);

    /** permissionKeys 由服务端枚举构造，不能是客户端任意字符串或空列表。 */
    List<TbAdminPermissionGrant> enabledGrants(@Param("subjectUserId") Long subjectUserId,
            @Param("permissionKeys") List<String> permissionKeys, @Param("lock") boolean lock);
}
