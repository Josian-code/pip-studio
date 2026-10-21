package com.pip.studio.module.inspiration.service.hotspot;

import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationItemObservationMapper;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 用同名 VALUES CTE 隔离真实表的只读 SQL 语义测试，不写业务库或创建表。
 * 通过 -Dhotspot.heatRead.postgres.enabled=true 启用。
 */
@EnabledIfSystemProperty(named = "hotspot.heatRead.postgres.enabled", matches = "true")
class HotspotHeatReadQueryPostgresTest {

    private static final LocalDateTime CALCULATED_AT = LocalDateTime.of(2026, 10, 12, 8, 0);

    @Test
    @Timeout(45)
    void latestObservationsDeduplicateRequestedIdsAndKeepTimeStatusAndTieBreakSemantics() throws Exception {
        String fixture = """
                tb_inspiration_item_observation (
                    f_observation_date, f_id, f_collect_record_id, f_channel_item_id,
                    f_captured_time, f_rank_no, f_raw_heat_value, f_heat_score,
                    f_observation_status, f_hit_in_record
                ) AS (VALUES
                    (DATE '2026-10-12', 1::bigint, 1001::bigint, 101::bigint,
                     TIMESTAMP '2026-10-12 07:40', 9, 10::numeric, 50::numeric, 'observed'::text, true),
                    ('2026-10-12', 2, 1002, 101, '2026-10-12 07:50', 8, 20, 50, 'observed', true),
                    ('2026-10-12', 3, 1003, 101, '2026-10-12 07:50', 7, 30, 50, 'observed', true),
                    ('2026-10-12', 4, 1004, 101, '2026-10-12 08:00', 2, 40, 50, 'observed', true),
                    ('2026-10-12', 5, 1005, 101, '2026-10-12 08:01', 2, 50, 50, 'observed', true),
                    ('2026-10-12', 6, 1006, 101, '2026-10-12 07:55', 2, 60, 50, 'observed', false),
                    ('2026-10-12', 7, 1007, 101, '2026-10-12 07:56', 2, 70, 50, 'off_board', true),
                    ('2026-10-04', 8, 1008, 101, '2026-10-12 07:57', 2, 80, 50, 'observed', true),
                    ('2026-10-13', 9, 1009, 101, '2026-10-12 07:58', 2, 90, 50, 'observed', true),
                    ('2026-10-05', 10, 1010, 102, '2026-10-05 00:00', 3, 10, 50, 'observed', true),
                    ('2026-10-12', 11, 1011, 103, '2026-10-12 08:01', 2, 10, 50, 'observed', true)
                )
                """;
        String query = boundSql(TbInspirationItemObservationMapper.class, "listLatestHeatObservations", Map.of(
                "channelItemIds", List.of(101L, 101L, 102L, 103L, 999L),
                "cutoffDate", CALCULATED_AT.minusDays(7).toLocalDate(), "capturedBefore", CALCULATED_AT));

        assertThat(executeSelect(fixture, query, "\"channelItemId\", \"id\", \"rankNo\"",
                "\"channelItemId\", \"capturedTime\" DESC, \"id\" DESC"))
                .containsExactly("101\t3\t7", "101\t2\t8", "102\t10\t3");
    }

    @Test
    @Timeout(45)
    void sourceRowsExcludeUnrelatedHistoryWhileChannelCapacityKeepsTheOriginalEligibleRange() throws Exception {
        String fixture = """
                tb_inspiration_channel_item (
                    f_id, f_channel_id, f_current_rank_no, f_heat_available, f_current_raw_heat_value,
                    f_heat_score, f_meta_json, f_last_seen_time, f_presence_status, f_deleted, f_expire_time
                ) AS (VALUES
                    (101::bigint, 201::bigint, 1, true, 10::numeric, 20::numeric,
                     '{"heatEvidence":{"sourceTopN":5}}'::jsonb, TIMESTAMP '2026-10-12 07:00',
                     'active'::text, 0, TIMESTAMP '2026-10-13 08:00'),
                    (102,201,2,true,10,20,'{"heatEvidence":{"sourceTopN":"10.9"}}','2026-10-12 07:00','off_board',0,'2026-10-13'),
                    (103,201,3,true,10,20,'{"heatEvidence":{"sourceTopN":1000}}','2026-10-12 07:00','off_board',0,'2026-10-13'),
                    (104,201,4,true,10,20,'{}','2026-10-12 07:00','stale',0,'2026-10-13'),
                    (105,201,5,true,10,20,'{"heatEvidence":{"sourceTopN":99}}','2026-10-12 07:00','active',0,'2026-10-11'),
                    (106,201,6,true,10,0,'{"heatEvidence":{"sourceTopN":98}}','2026-10-12 07:00','off_board',0,'2026-10-13'),
                    (107,201,7,true,10,20,'{"heatEvidence":{"sourceTopN":5}}','2026-10-12 07:00','stale',0,'2026-10-13'),
                    (108,201,8,true,10,20,'{"heatEvidence":{"sourceTopN":97}}','2026-10-12 07:00','active',1,'2026-10-13'),
                    (109,201,9,true,10,20,'{"heatEvidence":{"sourceTopN":96}}','2026-10-05 07:59','active',0,'2026-10-13'),
                    (110,202,10,true,10,20,'{"heatEvidence":{"sourceTopN":95}}','2026-10-12 07:00','active',0,'2026-10-13'),
                    (111,201,11,true,10,20,'{"heatEvidence":{"sourceTopN":94}}','2026-10-12 07:00','suppressed',0,'2026-10-13'),
                    (112,201,12,true,10,20,'{"heatEvidence":{"sourceTopN":93}}','2026-10-12 07:00','active',0,'2026-10-12 08:00')
                )
                """;
        var parameters = Map.<String, Object>of("channelIds", List.of(201L),
                "candidateItemIds", List.of(102L, 106L, 107L, 111L),
                "cutoffTime", CALCULATED_AT.minusDays(7), "calculatedAt", CALCULATED_AT);
        String items = boundSql(TbInspirationChannelItemMapper.class, "listHeatRecalculationItems", parameters);
        assertThat(executeSelect(fixture, items, "\"id\", \"presenceStatus\"", "\"id\""))
                .containsExactly("101\tactive", "102\toff_board", "107\tstale");

        String capacities = boundSql(TbInspirationChannelItemMapper.class, "listHeatRecalculationCapacities", parameters);
        var values = executeSelect(fixture, capacities, "\"sourceTopNsJson\"", "\"channelId\"");
        assertThat(values).hasSize(1);
        List<String> capacityValues = new ArrayList<>();
        JsonPayloads.parseJson(values.getFirst()).forEach(value -> capacityValues.add(value.toString()));
        assertThat(capacityValues).containsExactlyInAnyOrder("5", "\"10.9\"", "1000", "null");
    }

    private String boundSql(Class<?> mapper, String method, Map<String, Object> parameters) throws Exception {
        var configuration = new Configuration();
        Path path = Path.of("src/main/resources/mapper", mapper.getSimpleName() + ".xml");
        try (var input = Files.newInputStream(path)) {
            new XMLMapperBuilder(input, configuration, path.toString(), configuration.getSqlFragments()).parse();
        }
        var bound = configuration.getMappedStatement(mapper.getName() + "." + method).getBoundSql(parameters);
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
        return sql.toString();
    }

    private List<String> executeSelect(String fixture, String query, String columns, String order) throws Exception {
        String container = System.getProperty("hotspot.heatRead.postgres.container", "pip-studio-postgres");
        var process = new ProcessBuilder("docker", "exec", "-i", container, "psql",
                "-U", "pip_studio", "-d", "pip_studio", "-X", "-v", "ON_ERROR_STOP=1", "-qAt", "-F", "\t")
                .redirectErrorStream(true).start();
        try {
            String sql = "BEGIN READ ONLY;\nWITH " + fixture + ", actual_result AS (" + query + ")\nSELECT "
                    + columns + " FROM actual_result ORDER BY " + order + ";\nROLLBACK;\n";
            try (var input = process.getOutputStream()) {
                input.write(sql.getBytes(StandardCharsets.UTF_8));
            }
            assertThat(process.waitFor(30, TimeUnit.SECONDS)).as("read-only heat fixture completed").isTrue();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertThat(process.exitValue()).as(output).isZero();
            return output.lines().filter(line -> !line.isBlank()).toList();
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
    }
}
