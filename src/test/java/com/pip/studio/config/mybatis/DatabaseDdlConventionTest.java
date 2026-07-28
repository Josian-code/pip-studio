package com.pip.studio.config.mybatis;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 项目数据库 DDL 约束边界测试。
 */
class DatabaseDdlConventionTest {

    private static final Pattern CHECK_CONSTRAINT = Pattern.compile("\\bCHECK\\s*\\(");
    private static final Pattern TRIGGER = Pattern.compile("\\bCREATE\\s+(?:OR\\s+REPLACE\\s+)?TRIGGER\\b");
    private static final Pattern VIEW = Pattern.compile(
            "\\bCREATE\\s+(?:OR\\s+REPLACE\\s+)?(?:MATERIALIZED\\s+)?VIEW\\b"
    );
    private static final Pattern REFERENCES_CLAUSE = Pattern.compile(
            "\\bREFERENCES\\s+[A-Z_\\\"][A-Z0-9_\\.\\\"]*\\s*\\("
    );
    private static final Pattern LINE_COMMENT = Pattern.compile("--.*?$", Pattern.MULTILINE);
    private static final Pattern BLOCK_COMMENT = Pattern.compile("/\\*.*?\\*/", Pattern.DOTALL);

    @Test
    void schemaScriptsDoNotUseForeignKeysChecksTriggersOrViews() throws Exception {
        try (var paths = Files.walk(Path.of("sql"))) {
            for (Path sqlFile : paths
                    .filter(Files::isRegularFile)
                    .filter(path -> path.toString().endsWith(".sql"))
                    .toList()) {
                String ddl = sqlWithoutComments(Files.readString(sqlFile))
                        .toUpperCase(Locale.ROOT);
                assertThat(ddl)
                        .as(sqlFile.toString())
                        .doesNotContain("FOREIGN KEY");
                assertThat(REFERENCES_CLAUSE.matcher(ddl).find())
                        .as(sqlFile + " must not use REFERENCES clauses")
                        .isFalse();
                assertThat(CHECK_CONSTRAINT.matcher(ddl).find())
                        .as(sqlFile + " must not use CHECK constraints")
                        .isFalse();
                assertThat(TRIGGER.matcher(ddl).find())
                        .as(sqlFile + " must not create triggers")
                        .isFalse();
                assertThat(VIEW.matcher(ddl).find())
                        .as(sqlFile + " must not create views")
                        .isFalse();
            }
        }
    }

    private String sqlWithoutComments(String sql) {
        String withoutBlockComments = BLOCK_COMMENT.matcher(sql).replaceAll(" ");
        return LINE_COMMENT.matcher(withoutBlockComments).replaceAll(" ");
    }
}
