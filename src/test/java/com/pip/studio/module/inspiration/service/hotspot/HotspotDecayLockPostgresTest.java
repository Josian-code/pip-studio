package com.pip.studio.module.inspiration.service.hotspot;

import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** 两个真实 PostgreSQL 会话验证衰减跳锁及下轮补偿；仅操作随机隔离 schema。 */
@EnabledIfSystemProperty(named = "hotspot.decay.postgres.enabled", matches = "true")
class HotspotDecayLockPostgresTest {

    @Test
    @Timeout(45)
    void skipsCollectorLockedRowAndMarksItOnNextScanWithoutDuplicatingVersions() throws Exception {
        String schema = "test_decay_" + UUID.randomUUID().toString().replace("-", "");
        String scope = "SET search_path TO " + schema + "; SET statement_timeout = '3s';\n";
        Process collector = null;
        try {
            execute("CREATE SCHEMA " + schema + ";\n" + scope + """
                    CREATE TABLE tb_hotspot_item (
                        f_id bigint PRIMARY KEY, f_display_status text DEFAULT 'active',
                        f_last_seen_time timestamp DEFAULT '2026-10-14 06:00',
                        f_deleted int DEFAULT 0, f_refresh_time int DEFAULT 0,
                        f_version int DEFAULT 0, f_update_time timestamp,
                        f_heat_score_time timestamp, f_source_channel_item_ids_json jsonb DEFAULT '[101,102]'
                    );
                    CREATE TABLE tb_inspiration_channel (
                        f_id bigint PRIMARY KEY, f_deleted int DEFAULT 0, f_refresh_interval_seconds int DEFAULT 1800
                    );
                    CREATE TABLE tb_inspiration_channel_item (
                        f_id bigint PRIMARY KEY, f_channel_id bigint, f_deleted int DEFAULT 0,
                        f_presence_status text DEFAULT 'off_board', f_heat_score numeric DEFAULT 50,
                        f_expire_time timestamp DEFAULT '2026-10-15',
                        f_last_seen_time timestamp DEFAULT '2026-10-14 06:00'
                    );
                    INSERT INTO tb_inspiration_channel (f_id) VALUES (201);
                    INSERT INTO tb_inspiration_channel_item (f_id,f_channel_id) VALUES (101,201),(102,201);
                    INSERT INTO tb_hotspot_item (f_id) SELECT generate_series(1,8);
                    UPDATE tb_hotspot_item SET f_refresh_time=1 WHERE f_id=3;
                    UPDATE tb_hotspot_item SET f_deleted=1 WHERE f_id=4;
                    UPDATE tb_hotspot_item SET f_last_seen_time='2026-10-01' WHERE f_id=5;
                    UPDATE tb_hotspot_item SET f_heat_score_time='2026-10-14 07:59' WHERE f_id=6;
                    UPDATE tb_hotspot_item SET f_display_status='expired' WHERE f_id=7;
                    UPDATE tb_hotspot_item SET f_display_status='suppressed' WHERE f_id=8;
                    """);
            collector = startPsql();
            collector.getOutputStream().write((scope + """
                    BEGIN;
                    INSERT INTO tb_hotspot_item (f_id) VALUES (2)
                    ON CONFLICT (f_id) DO UPDATE SET f_version=tb_hotspot_item.f_version+1;
                    SELECT 'collector_locked';
                    """).getBytes(StandardCharsets.UTF_8));
            collector.getOutputStream().flush();
            var output = new BufferedReader(new InputStreamReader(collector.getInputStream(), StandardCharsets.UTF_8));
            assertThat(output.readLine()).isEqualTo("collector_locked");

            String mark = decaySql() + ";\n";
            String rows = "SELECT f_id,f_refresh_time,f_version FROM tb_hotspot_item ORDER BY f_id;\n";
            assertThat(execute(scope + mark + rows).lines()).containsExactly(
                    "1|1|1", "2|0|0", "3|1|0", "4|0|0", "5|0|0", "6|0|0", "7|0|0", "8|1|1");

            // 采集持有第二行时仍能继续写第一行，衰减扫描没有反向等待。
            collector.getOutputStream().write("UPDATE tb_hotspot_item SET f_version=f_version+1 WHERE f_id=1; COMMIT;\n"
                    .getBytes(StandardCharsets.UTF_8));
            collector.getOutputStream().close();
            assertThat(collector.waitFor(10, TimeUnit.SECONDS)).isTrue();
            assertThat(collector.exitValue()).isZero();
            assertThat(execute(scope + mark + mark + rows).lines()).containsExactly(
                    "1|1|2", "2|1|2", "3|1|0", "4|0|0", "5|0|0", "6|0|0", "7|0|0", "8|1|1");
        } finally {
            if (collector != null && collector.isAlive()) {
                collector.getOutputStream().close();
                if (!collector.waitFor(5, TimeUnit.SECONDS)) collector.destroyForcibly();
            }
            execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE;");
        }
    }

    private String decaySql() throws Exception {
        var configuration = new Configuration();
        Path path = Path.of("src/main/resources/mapper/TbHotspotItemMapper.xml");
        try (var input = Files.newInputStream(path)) {
            new XMLMapperBuilder(input, configuration, path.toString(), configuration.getSqlFragments()).parse();
        }
        var now = LocalDateTime.of(2026, 10, 14, 8, 0);
        var parameters = Map.of("calculatedAt", now, "cutoffTime", now.minusDays(7));
        var bound = configuration.getMappedStatement(TbHotspotItemMapper.class.getName() + ".markDecayHotspotsDirty")
                .getBoundSql(parameters);
        String sql = bound.getSql();
        for (var mapping : bound.getParameterMappings()) {
            sql = sql.replaceFirst("\\?", "TIMESTAMP '" + parameters.get(mapping.getProperty()) + "'");
        }
        return sql;
    }

    private Process startPsql() throws Exception {
        return new ProcessBuilder("docker", "exec", "-i",
                System.getProperty("hotspot.decay.postgres.container", "pip-studio-postgres"),
                "psql", "-U", "pip_studio", "-d", "pip_studio", "-X", "-qAt", "-v", "ON_ERROR_STOP=1")
                .redirectErrorStream(true).start();
    }

    private String execute(String sql) throws Exception {
        Process process = startPsql();
        try {
            try (var input = process.getOutputStream()) {
                input.write(sql.getBytes(StandardCharsets.UTF_8));
            }
            assertThat(process.waitFor(10, TimeUnit.SECONDS)).as("fixture SQL completed").isTrue();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
            assertThat(process.exitValue()).as(output).isZero();
            return output;
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
    }
}
