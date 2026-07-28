package com.pip.studio.module.audit.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.audit.entity.TbAuditLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 操作审计日志表 Mapper。
 */
@Mapper
public interface TbAuditLogMapper extends BaseMapper<TbAuditLog> {
}
