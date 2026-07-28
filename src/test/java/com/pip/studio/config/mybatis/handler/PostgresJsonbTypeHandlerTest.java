package com.pip.studio.config.mybatis.handler;

import org.apache.ibatis.type.JdbcType;
import org.junit.jupiter.api.Test;
import org.postgresql.util.PGobject;

import java.sql.PreparedStatement;
import java.sql.ResultSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PostgresJsonbTypeHandlerTest {

    private final PostgresJsonbTypeHandler typeHandler = new PostgresJsonbTypeHandler();

    @Test
    void bindsRawJsonAsPostgresqlJsonb() throws Exception {
        PreparedStatement statement = mock(PreparedStatement.class);

        typeHandler.setNonNullParameter(statement, 3, "{\"status\":\"ok\"}", JdbcType.OTHER);

        PGobject expected = new PGobject();
        expected.setType("jsonb");
        expected.setValue("{\"status\":\"ok\"}");
        verify(statement).setObject(3, expected);
    }

    @Test
    void readsJsonbAndNullValues() throws Exception {
        ResultSet resultSet = mock(ResultSet.class);
        PGobject jsonb = new PGobject();
        jsonb.setType("jsonb");
        jsonb.setValue("{\"status\":\"ok\"}");
        when(resultSet.getObject("payload")).thenReturn(jsonb);

        assertEquals("{\"status\":\"ok\"}", typeHandler.getNullableResult(resultSet, "payload"));
        when(resultSet.getObject("payload")).thenReturn(null);
        assertNull(typeHandler.getNullableResult(resultSet, "payload"));
    }
}
