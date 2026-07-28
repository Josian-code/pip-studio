package com.pip.studio.config.mybatis.handler;

import org.apache.ibatis.type.JdbcType;
import org.apache.ibatis.type.MappedJdbcTypes;
import org.apache.ibatis.type.MappedTypes;

import java.util.List;

/**
 * List<Long>和Json之间的转化
 */
@MappedTypes(List.class)
@MappedJdbcTypes(JdbcType.VARCHAR)
public class LongListTypeHandler extends ListTypeHandler<Long> {
    /**
     * 返回 Long 类型，供 JSON 反序列化使用。
     *
     * @return Long 类型
     */
    @Override
    protected Class<Long> getType() {
        return Long.class;
    }
}
