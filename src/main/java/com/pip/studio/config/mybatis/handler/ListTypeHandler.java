package com.pip.studio.config.mybatis.handler;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.lang3.StringUtils;
import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.springframework.util.CollectionUtils;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 *  List泛型处理器
 */
public abstract class ListTypeHandler<T> extends BaseTypeHandler<List<T>> {
    // List 与 JSON 字符串转换共用的线程安全 ObjectMapper。
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    /**
     * 具体类型,由子类实现
     *
     * @return 具体类型
     */
    protected abstract Class<T> getType();

    /**
     * 将 List 参数序列化为 JSON 字符串写入数据库。
     *
     * @param ps        预编译语句
     * @param i         参数位置
     * @param parameter List 参数
     * @param jdbcType  JDBC 类型
     * @throws SQLException 数据库写入异常
     */
    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, List<T> parameter, JdbcType jdbcType) throws SQLException {
        String context = CollectionUtils.isEmpty(parameter) ? "[]" : toJsonString(parameter);
        ps.setString(i, context);
    }

    /**
     * 按字段名读取 JSON 字符串并转换为 List。
     *
     * @param rs         结果集
     * @param columnName 字段名
     * @return List 结果
     * @throws SQLException 数据库读取异常
     */
    @Override
    public List<T> getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return getResult(rs.getString(columnName));
    }

    /**
     * 按字段位置读取 JSON 字符串并转换为 List。
     *
     * @param rs          结果集
     * @param columnIndex 字段位置
     * @return List 结果
     * @throws SQLException 数据库读取异常
     */
    @Override
    public List<T> getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return getResult(rs.getString(columnIndex));
    }

    /**
     * 从存储过程结果中读取 JSON 字符串并转换为 List。
     *
     * @param cs          存储过程语句
     * @param columnIndex 字段位置
     * @return List 结果
     * @throws SQLException 数据库读取异常
     */
    @Override
    public List<T> getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return getResult(cs.getString(columnIndex));
    }

    /**
     * 根据 JSON 字符串格式化成 List。
     *
     * @param context JSON 字符串
     * @return List 结果
     */
    private List<T> getResult(String context) throws SQLException {
        if (StringUtils.isBlank(context)) {
            return new ArrayList<>();
        }
        try {
            return OBJECT_MAPPER.readValue(
                    context,
                    OBJECT_MAPPER.getTypeFactory().constructCollectionType(List.class, getType())
            );
        } catch (JsonProcessingException ex) {
            throw new SQLException("Invalid JSON list value", ex);
        }
    }

    private String toJsonString(List<T> parameter) throws SQLException {
        try {
            return OBJECT_MAPPER.writeValueAsString(parameter);
        } catch (JsonProcessingException ex) {
            throw new SQLException("Failed to serialize JSON list value", ex);
        }
    }
}
