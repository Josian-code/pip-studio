package com.pip.studio.module.inspiration.service.hotspot;

import com.pip.studio.module.inspiration.entity.TbHotspotItem;
import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** 显式指定隔离测试容器，用两个真实事务验证重算写回跳锁、版本保护和后续补偿。 */
@EnabledIfSystemProperty(named = "hotspot.heatWrite.postgres.container", matches = ".+")
class HotspotHeatWriteLockPostgresTest {

    @ParameterizedTest
    @CsvSource({"clearHeatRecalculationDirty,true", "updateIncrementalHeat,true", "updateIncrementalHeat,false"})
    @Timeout(45)
    void skipsBusyRowsWithinTheWriteTransactionAndProcessesThemAfterCollectorCommit(
            String method, boolean requireDirty) throws Exception {
        String schema = "test_heat_write_" + UUID.randomUUID().toString().replace("-", "");
        String scope = "SET search_path TO " + schema + "; SET statement_timeout = '3s';\n";
        String rows = "SELECT f_id,f_refresh_time,f_version,f_heat_score FROM tb_hotspot_item ORDER BY f_id;";
        boolean clearOnly = method.equals("clearHeatRecalculationDirty");
        try (var fixture = new Psql()) {
            fixture.query("CREATE SCHEMA " + schema + ";" + scope + """
                    CREATE TABLE tb_hotspot_item (
                        f_id bigint PRIMARY KEY, f_refresh_time bigint DEFAULT 1,
                        f_version bigint DEFAULT 0, f_deleted int DEFAULT 0,
                        f_heat_score numeric DEFAULT 10, f_heat_change numeric DEFAULT 5,
                        f_heat_score_time timestamp, f_channel_coverage_count int DEFAULT 2,
                        f_platform_coverage_count int DEFAULT 1, f_trend_status text DEFAULT 'stable',
                        f_display_status text DEFAULT 'active', f_suppression_reason text DEFAULT 'none',
                        f_merge_evidence_json jsonb DEFAULT '{}', f_update_time timestamp
                    );
                    INSERT INTO tb_hotspot_item (f_id) SELECT generate_series(1,8);
                    UPDATE tb_hotspot_item SET f_version=1 WHERE f_id=4;
                    UPDATE tb_hotspot_item SET f_deleted=1 WHERE f_id=5;
                    UPDATE tb_hotspot_item SET f_refresh_time=0 WHERE f_id=6;
                    UPDATE tb_hotspot_item SET f_heat_score=20 WHERE f_id=7;
                    """);
            try (var collector = new Psql(); var heat = new Psql()) {
                collector.query(scope + "BEGIN; UPDATE tb_hotspot_item SET f_version=f_version+1 WHERE f_id=2;");
                // 模拟 persistBatch 先写 changed，再写 unchanged，第一条语句的行锁仍未释放。
                heat.query(scope + "BEGIN;" + sql("updateIncrementalHeat", true, List.of(item(1, 0))));
                heat.query(sql(method, requireDirty, List.of(
                        item(2, 0), item(3, 0), item(4, 0), item(5, 0), item(6, 0), item(7, 0))));
                assertThat(heat.query(rows)).containsExactly(
                        "1|0|1|20", "2|1|0|10", clearOnly ? "3|0|0|10" : "3|0|1|20",
                        "4|1|1|10", "5|1|0|10", requireDirty ? "6|0|0|10" : "6|0|1|20",
                        clearOnly ? "7|0|0|20" : "7|1|0|20", "8|1|0|10");
                heat.query("COMMIT;");
                collector.query("UPDATE tb_hotspot_item SET f_version=f_version+1 WHERE f_id=1; COMMIT;");

                // 采集提交后，旧版本结果仍不能覆盖新事实或错误清除脏标记。
                heat.query(sql(method, requireDirty, List.of(item(2, 0))));
                assertThat(heat.query("SELECT f_refresh_time,f_version,f_heat_score FROM tb_hotspot_item WHERE f_id=2;"))
                        .containsExactly("1|1|10");
                heat.query(sql(method, requireDirty, List.of(item(2, 1))));
                assertThat(heat.query("SELECT f_refresh_time,f_version,f_heat_score FROM tb_hotspot_item WHERE f_id=2;"))
                        .containsExactly(clearOnly ? "0|1|10" : "0|2|20");
                if (clearOnly) {
                    assertThat(heat.query("SELECT f_update_time IS NULL,f_heat_score_time IS NULL FROM tb_hotspot_item WHERE f_id=2;"))
                            .containsExactly("t|t");
                }
            } finally {
                fixture.query("DROP SCHEMA " + schema + " CASCADE;");
            }
        }
    }

    private TbHotspotItem item(long id, long version) {
        var item = new TbHotspotItem();
        item.setId(id);
        item.setVersion(version);
        item.setHeatScore(new BigDecimal("20"));
        item.setHeatChange(new BigDecimal("5"));
        item.setChannelCoverageCount(2);
        item.setPlatformCoverageCount(1);
        item.setTrendStatus("stable");
        item.setDisplayStatus("active");
        item.setSuppressionReason("none");
        item.setMergeEvidenceJson("{}");
        return item;
    }

    private String sql(String method, boolean requireDirty, List<TbHotspotItem> items) throws Exception {
        var configuration = new Configuration();
        Path path = Path.of("src/main/resources/mapper/TbHotspotItemMapper.xml");
        try (var input = Files.newInputStream(path)) {
            new XMLMapperBuilder(input, configuration, path.toString(), configuration.getSqlFragments()).parse();
        }
        var parameters = Map.of("items", items, "requireDirty", requireDirty,
                "calculatedAt", LocalDateTime.of(2026, 10, 15, 8, 0));
        var bound = configuration.getMappedStatement(TbHotspotItemMapper.class.getName() + "." + method)
                .getBoundSql(parameters);
        var metadata = configuration.newMetaObject(parameters);
        var parts = bound.getSql().split("\\?", -1);
        assertThat(parts).hasSize(bound.getParameterMappings().size() + 1);
        var sql = new StringBuilder(parts[0]);
        for (int index = 0; index < bound.getParameterMappings().size(); index++) {
            String property = bound.getParameterMappings().get(index).getProperty();
            Object value = bound.hasAdditionalParameter(property)
                    ? bound.getAdditionalParameter(property) : metadata.getValue(property);
            sql.append(value instanceof Number ? value : "'" + value.toString().replace("'", "''") + "'")
                    .append(parts[index + 1]);
        }
        return sql.append(';').toString();
    }

    private static final class Psql implements AutoCloseable {
        private final Process process;
        private final BufferedReader output;

        private Psql() throws Exception {
            process = new ProcessBuilder("docker", "exec", "-i",
                    System.getProperty("hotspot.heatWrite.postgres.container"),
                    "psql", "-U", "pip_studio", "-d", "pip_studio", "-X", "-qAt", "-v", "ON_ERROR_STOP=1")
                    .redirectErrorStream(true).start();
            output = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
        }

        private List<String> query(String sql) throws Exception {
            process.getOutputStream().write((sql + "\nSELECT 'fixture_done';\n").getBytes(StandardCharsets.UTF_8));
            process.getOutputStream().flush();
            var rows = new ArrayList<String>();
            String line;
            while ((line = output.readLine()) != null && !line.equals("fixture_done")) rows.add(line);
            assertThat(line).as("SQL completed: %s", rows).isEqualTo("fixture_done");
            return rows;
        }

        @Override
        public void close() throws Exception {
            process.getOutputStream().close();
            if (!process.waitFor(5, TimeUnit.SECONDS)) process.destroyForcibly();
            output.close();
        }
    }
}
