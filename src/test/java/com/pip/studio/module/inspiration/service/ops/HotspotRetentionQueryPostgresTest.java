package com.pip.studio.module.inspiration.service.ops;

import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationCollectRecordMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationIndustryRelationMapper;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** 实际 Mapper SQL 只访问会话临时表，搜索路径排除业务表，最后回滚整个夹具事务。 */
@EnabledIfSystemProperty(named = "hotspot.retention.postgres.enabled", matches = "true")
class HotspotRetentionQueryPostgresTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 12, 8, 0);

    @Test
    @Timeout(45)
    void expirationIsBoundedAndPhysicalDeleteRechecksManualAndLiveSources() throws Exception {
        String fixture = commonTables() + """
                CREATE TEMP TABLE tb_hotspot_item (
                    f_id bigint PRIMARY KEY, f_first_seen_time timestamp, f_last_seen_time timestamp,
                    f_display_status text, f_trend_status text, f_deleted integer DEFAULT 0,
                    f_refresh_time integer DEFAULT 1, f_heat_score numeric DEFAULT 50,
                    f_heat_score_time timestamp, f_version integer DEFAULT 1, f_update_time timestamp,
                    f_source_channel_item_ids_json jsonb DEFAULT '[]'
                ) ON COMMIT DROP;
                INSERT INTO tb_hotspot_item (f_id,f_first_seen_time,f_last_seen_time,f_display_status,
                    f_source_channel_item_ids_json) VALUES
                    (1,'2026-10-01','2026-10-01','active','[]'),
                    (2,'2026-10-01','2026-10-01','active','[]'),
                    (3,'2026-10-01','2026-10-01','active','[103]'),
                    (4,'2026-10-01','2026-10-11','active','[]');
                INSERT INTO tb_inspiration_channel_item (f_id,f_expire_time) VALUES (103,'2026-10-13');
                INSERT INTO tb_inspiration_industry_relation VALUES ('hotspot_item',2,'manual',0);
                """;
        var parameters = parameters();
        parameters.put("limit", 1);
        String first = sql(TbHotspotItemMapper.class, "expireOutsideRetentionWindow", parameters);
        parameters.put("afterId", 1L);
        String second = sql(TbHotspotItemMapper.class, "expireOutsideRetentionWindow", parameters);
        parameters.put("limit", 500);
        String candidates = sql(TbHotspotItemMapper.class, "listExpiredRetentionCandidates", parameters);
        parameters.put("itemIds", List.of(1L, 2L, 3L, 4L));
        String delete = sql(TbHotspotItemMapper.class, "physicalDeleteExpiredRetentionItems", parameters);
        assertThat(execute(fixture + first + ";\n" + second + ";\n"
                + "SELECT 'state',f_id,f_display_status,f_refresh_time,f_version FROM tb_hotspot_item ORDER BY f_id;\n"
                + candidates + ";\n"
                // 模拟选中以后、DELETE 开始以前出现的人工关系，DELETE 必须重新检查。
                + "INSERT INTO tb_inspiration_industry_relation VALUES ('hotspot_item',1,'manual',0);\n"
                + delete + ";\nSELECT 'remaining',count(*) FROM tb_hotspot_item;\n"))
                .containsExactly("1", "2", "state\t1\texpired\t0\t2", "state\t2\texpired\t0\t2",
                        "state\t3\tactive\t1\t1", "state\t4\tactive\t1\t1", "1", "remaining\t4");
    }

    @Test
    @Timeout(45)
    void channelCleanupRetainsSharedObjectKeysManualTargetsAndRenewedRows() throws Exception {
        String fixture = commonTables() + """
                INSERT INTO tb_inspiration_user_item_state VALUES
                    (1,false,false,''),(5,true,false,''),(5,false,false,'keep');
                INSERT INTO tb_inspiration_channel_item (f_id,f_expire_time,f_content_storage_key,f_deleted) VALUES
                    (1,'2026-10-01',NULL,0),(2,'2026-10-01','shared-key',0),
                    (3,'2026-10-01',NULL,0),(4,'2026-10-13',NULL,0),
                    (5,'2026-10-01',NULL,1),(6,'2026-10-01','shared-key',1);
                INSERT INTO tb_inspiration_industry_relation VALUES
                    ('channel_item',1,'automatic',0),('channel_item',2,'automatic',0),
                    ('channel_item',3,'manual',1),('channel_item',5,'automatic',1);
                """;
        var parameters = parameters();
        String candidates = sql(TbInspirationChannelItemMapper.class, "listExpiredRetentionCandidates", parameters);
        parameters.put("itemIds", List.of(1L, 2L, 3L, 4L, 5L, 6L));
        String mark = sql(TbInspirationChannelItemMapper.class, "markExpiredRetentionCandidates", parameters);
        String delete = sql(TbInspirationChannelItemMapper.class, "physicalDeleteExpiredRetentionItems", parameters);
        String relations = sql(TbInspirationIndustryRelationMapper.class, "physicalDeleteAutomaticForTargets",
                Map.of("targetType", "channel_item", "targetIds", List.of(1L, 5L)));
        assertThat(execute(fixture
                + "SELECT 'candidate',\"id\" FROM (" + candidates + ") c ORDER BY \"id\";\n"
                + "WITH updated AS (" + mark + ") SELECT 'hidden',f_id FROM updated ORDER BY f_id;\n"
                + delete + " ORDER BY f_id;\n"
                + "SELECT 'saved',f_item_id,f_note FROM tb_inspiration_user_item_state ORDER BY f_note;\n"
                + relations + ";\n"
                + "SELECT 'kept',f_id,f_deleted,coalesce(f_content_storage_key,'-') FROM tb_inspiration_channel_item ORDER BY f_id;\n"
                + "SELECT 'relation',f_target_id,f_match_type FROM tb_inspiration_industry_relation ORDER BY f_target_id;\n"))
                .containsExactly("candidate\t1", "candidate\t2", "candidate\t5",
                        "hidden\t1", "hidden\t2", "1", "5", "saved\t5\t", "saved\t5\tkeep",
                        "kept\t2\t1\tshared-key", "kept\t3\t0\t-", "kept\t4\t0\t-", "kept\t6\t1\tshared-key",
                        "relation\t2\tautomatic", "relation\t3\tmanual");
    }

    @Test
    @Timeout(45)
    void collectRecordCleanupIsBoundedAndKeepsRunningEvidenceAndChannelReferences() throws Exception {
        String fixture = """
                CREATE TEMP TABLE tb_inspiration_collect_record (
                    f_id bigint PRIMARY KEY, f_finished_time timestamp, f_started_time timestamp,
                    f_create_time timestamp, f_status text, f_diagnostic_json jsonb DEFAULT '{}'
                ) ON COMMIT DROP;
                CREATE TEMP TABLE tb_inspiration_channel (
                    f_id bigint PRIMARY KEY, f_deleted integer, f_last_collect_record_id bigint,
                    f_last_snapshot_collect_record_id bigint
                ) ON COMMIT DROP;
                INSERT INTO tb_inspiration_collect_record (f_id,f_finished_time,f_status,f_diagnostic_json) VALUES
                    (1,'2026-10-01','succeeded','{}'),(2,'2026-10-01','failed','{}'),
                    (3,'2026-10-01','failed','{"failureEvidence":{"storageKey":"shared"}}'),
                    (4,'2026-10-01','running','{}'),(5,'2026-10-11','succeeded','{}'),
                    (6,'2026-10-01','succeeded','{}'),(7,'2026-10-01','succeeded','{}');
                INSERT INTO tb_inspiration_channel VALUES (101,0,6,7);
                """;
        var parameters = parameters();
        parameters.put("limit", 1);
        String delete = sql(TbInspirationCollectRecordMapper.class, "physicalDeleteExpired", parameters);
        assertThat(execute(fixture + delete + ";\n"
                + "SELECT 'first',string_agg(f_id::text,',' ORDER BY f_id) FROM tb_inspiration_collect_record;\n"
                + delete + ";\n"
                + "SELECT 'second',string_agg(f_id::text,',' ORDER BY f_id) FROM tb_inspiration_collect_record;\n"))
                .containsExactly("first\t2,3,4,5,6,7", "second\t3,4,5,6,7");
    }

    private Map<String, Object> parameters() {
        var values = new HashMap<String, Object>();
        values.put("now", NOW);
        values.put("cutoff", NOW.minusDays(7));
        values.put("afterId", null);
        values.put("limit", 500);
        return values;
    }

    private String commonTables() {
        return """
                CREATE TEMP TABLE tb_inspiration_user_item_state (
                    f_item_id bigint, f_starred boolean, f_read_later boolean, f_note text
                );
                CREATE TEMP TABLE tb_inspiration_channel_item (
                    f_id bigint PRIMARY KEY, f_expire_time timestamp, f_deleted integer DEFAULT 0,
                    f_content_storage_key text, f_presence_status text DEFAULT 'active',
                    f_refresh_time integer DEFAULT 1, f_version integer DEFAULT 1, f_update_time timestamp
                ) ON COMMIT DROP;
                CREATE TEMP TABLE tb_inspiration_industry_relation (
                    f_target_type text, f_target_id bigint, f_match_type text, f_deleted integer
                ) ON COMMIT DROP;
                """;
    }

    private String sql(Class<?> mapper, String method, Map<String, Object> parameters) throws Exception {
        var configuration = new Configuration();
        Path path = Path.of("src/main/resources/mapper", mapper.getSimpleName() + ".xml");
        try (var input = Files.newInputStream(path)) {
            new XMLMapperBuilder(input, configuration, path.toString(), configuration.getSqlFragments()).parse();
        }
        var bound = configuration.getMappedStatement(mapper.getName() + "." + method).getBoundSql(parameters);
        var metadata = configuration.newMetaObject(parameters);
        var parts = bound.getSql().split("\\?", -1);
        assertThat(parts).hasSize(bound.getParameterMappings().size() + 1);
        var result = new StringBuilder(parts[0]);
        for (int index = 0; index < bound.getParameterMappings().size(); index++) {
            String property = bound.getParameterMappings().get(index).getProperty();
            Object value = bound.hasAdditionalParameter(property)
                    ? bound.getAdditionalParameter(property) : metadata.getValue(property);
            result.append(value instanceof Number ? value : "'" + value.toString().replace("'", "''") + "'")
                    .append(parts[index + 1]);
        }
        return result.toString();
    }

    private List<String> execute(String body) throws Exception {
        String container = System.getProperty("hotspot.retention.postgres.container", "pip-studio-postgres");
        var process = new ProcessBuilder("docker", "exec", "-i", container, "psql",
                "-U", "pip_studio", "-d", "pip_studio", "-X", "-v", "ON_ERROR_STOP=1", "-qAt", "-F", "\t")
                .redirectErrorStream(true).start();
        try {
            // 搜索路径仅包含会话临时 schema；遗漏夹具表时直接失败，不允许落到 public 真实表。
            String script = "BEGIN;\nSET LOCAL search_path TO pg_temp;\nSET LOCAL statement_timeout='10s';\n"
                    + "SET LOCAL lock_timeout='2s';\n" + body + "ROLLBACK;\n";
            try (var input = process.getOutputStream()) {
                input.write(script.getBytes(StandardCharsets.UTF_8));
            }
            assertThat(process.waitFor(30, TimeUnit.SECONDS)).as("isolated retention fixture completed").isTrue();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertThat(process.exitValue()).as(output).isZero();
            return output.lines().filter(line -> !line.isBlank()).toList();
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
    }
}
