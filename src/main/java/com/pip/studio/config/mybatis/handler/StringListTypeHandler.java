package com.pip.studio.config.mybatis.handler;

import org.apache.ibatis.type.JdbcType;
import org.apache.ibatis.type.MappedJdbcTypes;
import org.apache.ibatis.type.MappedTypes;

import java.util.List;

/**
 * List<String>和Json之间的转化
 */
@MappedTypes(List.class)
@MappedJdbcTypes(JdbcType.VARCHAR)
public class StringListTypeHandler extends ListTypeHandler<String> {
    /**
     * 返回 String 类型，供 JSON 反序列化使用。
     *
     * @return String 类型
     */
    @Override
    protected Class<String> getType() {
        return String.class;
    }
}
