package com.pip.studio.module.inspiration.service.hotspot;

import com.pip.studio.module.inspiration.entity.TbHotspotItem;
import com.pip.studio.module.inspiration.entity.TbInspirationChannelItem;
import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationItemObservationMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** 实际 Mapper 只访问会话临时表；不向业务表写入测试数据。 */
@EnabledIfSystemProperty(named = "hotspot.performance.postgres.enabled", matches = "true")
@Timeout(45)
class HotspotPerformanceQueryPostgresTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 12, 8, 0);

    @Test
    void platformPaginationAndHealthFilterKeepCountsAndCrossPlatformSourceCoverage() throws Exception {
        String fixture = tables("tb_inspiration_platform", "tb_inspiration_channel", "tb_inspiration_collect_record",
                "tb_inspiration_channel_item", "tb_hotspot_item", "tb_inspiration_user_follow") + """
                INSERT INTO tb_inspiration_platform (f_id,f_platform_key,f_platform_name,f_sort_weight) VALUES
                    (1,'a','A',1),(2,'b','B',2),(3,'c','C',3);
                """ + channels() + channelItems() + hotspots();
        var params = platformParams();
        params.put("offset", 1);
        String page = sql(TbInspirationPlatformMapper.class, "listAdminPlatformSummaries", params);
        String count = sql(TbInspirationPlatformMapper.class, "countAdminPlatformSummaries", params);
        params.put("offset", 0);
        params.put("healthStatus", "blocked");
        String filteredPage = sql(TbInspirationPlatformMapper.class, "listAdminPlatformSummaries", params);
        String filteredCount = sql(TbInspirationPlatformMapper.class, "countAdminPlatformSummaries", params);
        assertThat(execute(fixture
                + "SELECT platform_key,active_hotspot_count FROM (" + page + ") q;\n"
                + count + ";\n"
                + "SELECT platform_key,active_hotspot_count FROM (" + filteredPage + ") q;\n"
                + filteredCount + ";\n"))
                .containsExactly("b\t1", "3", "b\t1", "1");
    }

    @Test
    void channelRuntimeUpdatePreservesContentAndRejectsAStaleVersion() throws Exception {
        var item = new TbInspirationChannelItem();
        item.setId(101L); item.setVersion(0L); item.setCurrentRankNo(8); item.setHeatAvailable(true);
        item.setCurrentRawHeatText("12"); item.setCurrentRawHeatValue(new BigDecimal("12"));
        item.setHeatScore(new BigDecimal("65")); item.setMetricJson("{\"views\":12}");
        item.setLastSeenTime(NOW); item.setPresenceStatus("active"); item.setExpireTime(NOW.plusDays(7));
        item.setMetaJson("{\"heatEvidence\":{\"sourceTopN\":30}}");
        item.setTitle("must not overwrite"); item.setContentBody("must not overwrite");
        String update = sql(TbInspirationChannelItemMapper.class, "updateRuntimeBatch", Map.of("items", List.of(item)));
        assertThat(execute(tables("tb_inspiration_channel_item") + channelItems()
                + "WITH u AS (" + update + ") SELECT count(*) FROM u;\n"
                + "WITH u AS (" + update + ") SELECT count(*) FROM u;\n"
                + "SELECT f_title,f_content_body,f_current_rank_no,f_heat_score,f_version FROM tb_inspiration_channel_item WHERE f_id=101;\n"))
                .containsExactly("1", "0", "original\tbody\t8\t65.0000\t1");
    }

    @Test
    void hotspotRuntimeUpdateKeepsActiveHeatChangeDirtyFlagAndContent() throws Exception {
        var item = new TbHotspotItem();
        item.setId(201L); item.setVersion(0L); item.setHeatScore(new BigDecimal("65"));
        item.setHeatChange(BigDecimal.ZERO); item.setHeatScoreTime(NOW); item.setTrendStatus("stable");
        item.setLastSeenTime(NOW); item.setDisplayStatus("active"); item.setSuppressionReason("none");
        item.setMergeEvidenceJson("{}"); item.setRefreshTime(0L); item.setTitle("must not overwrite");
        String update = sql(TbHotspotItemMapper.class, "updateRuntimeBatch", Map.of("items", List.of(item)));
        assertThat(execute(tables("tb_hotspot_item") + hotspots()
                + "WITH u AS (" + update + ") SELECT count(*) FROM u;\n"
                + "WITH u AS (" + update + ") SELECT count(*) FROM u;\n"
                + "SELECT f_title,f_heat_change,f_refresh_time,f_version FROM tb_hotspot_item WHERE f_id=201;\n"))
                .containsExactly("1", "0", "hotspot\t7.0000\t1\t1");
    }

    @Test
    void trendKeepsBatchRanksTimeTiesNullHeatAndFutureSamplesBeforeLimiting() throws Exception {
        String fixture = tables("tb_inspiration_channel", "tb_inspiration_channel_item", "tb_inspiration_item_observation")
                + channels() + channelItems() + """
                UPDATE tb_inspiration_channel_item SET f_channel_id=1 WHERE f_id=102;
                INSERT INTO tb_inspiration_item_observation
                    (f_observation_date,f_id,f_collect_record_id,f_channel_item_id,f_hotspot_item_id,
                     f_captured_time,f_hit_in_record,f_heat_score,f_observation_status) VALUES
                    ('2026-10-12',1,11,101,201,'2026-10-12 06:00',true,60,'observed'),
                    ('2026-10-12',2,11,102,202,'2026-10-12 06:00',true,80,'observed'),
                    ('2026-10-12',3,12,101,201,'2026-10-12 07:00',false,70,'off_board'),
                    ('2026-10-12',4,12,102,202,'2026-10-12 07:00',true,70,'observed'),
                    ('2026-10-12',5,12,101,201,'2026-10-12 07:00',true,80,'observed'),
                    ('2026-10-12',6,13,101,201,'2026-10-12 08:00',false,NULL,'off_board'),
                    ('2026-10-12',7,13,102,202,'2026-10-12 08:00',true,90,'observed'),
                    ('2026-10-13',9,14,101,201,'2026-10-13 08:00',true,75,'observed'),
                    ('2026-10-11',10,10,101,201,'2026-10-11 08:00',true,65,'observed'),
                    ('2026-10-11',11,9,101,201,'2026-10-11 07:59',true,65,'observed');
                """;
        var params = new HashMap<String, Object>(Map.of("hotspotItemId", 201L, "channelKey", "a",
                "sinceTime", NOW.minusDays(1), "limit", 96));
        String full = sql(TbInspirationItemObservationMapper.class, "listTrendObservations", params);
        params.put("limit", 2);
        String limited = sql(TbInspirationItemObservationMapper.class, "listTrendObservations", params);
        assertThat(execute(fixture + "SELECT \"id\",\"heatRankNo\" FROM (" + full + ") q;\n"
                + "SELECT 'limited',\"id\",\"heatRankNo\" FROM (" + limited + ") q;\n"))
                .containsExactly("9\t1", "6\t2", "5\t1", "1\t2", "10\t1", "limited\t9\t1", "limited\t6\t2");
    }

    private String tables(String... names) {
        var result = new StringBuilder();
        for (String name : names) result.append("CREATE TEMP TABLE ").append(name)
                .append(" (LIKE public.").append(name).append(" INCLUDING DEFAULTS) ON COMMIT DROP;\n");
        return result.toString();
    }

    private String channels() {
        return """
                INSERT INTO tb_inspiration_channel (f_id,f_platform_id,f_source_scope,f_channel_key,f_channel_name,
                    f_collect_mode,f_adapter_code,f_config_hash,f_next_collect_time,f_lifecycle_status,f_hotlist_enabled,
                    f_config_status,f_compliance_status) VALUES
                    (1,1,'system','a','A','rss','rss','hash','2026-10-12','active',true,'ready','allowed'),
                    (2,2,'system','b','B','rss','rss','hash','2026-10-12','disabled',true,'ready','allowed');
                """;
    }

    private String channelItems() {
        return """
                INSERT INTO tb_inspiration_channel_item (f_id,f_channel_id,f_channel_item_key,f_title_fingerprint,
                    f_content_fingerprint,f_title,f_content_body,f_published_time,f_feed_time,f_first_seen_time,
                    f_last_seen_time,f_content_changed_time,f_expire_time) VALUES
                    (101,1,'item-a','title','content','original','body','2026-10-12','2026-10-12','2026-10-12',
                     '2026-10-12','2026-10-12','2026-10-19'),
                    (102,2,'item-b','title','content','original','body','2026-10-12','2026-10-12','2026-10-12',
                     '2026-10-12','2026-10-12','2026-10-19');
                """;
    }

    private String hotspots() {
        return """
                INSERT INTO tb_hotspot_item (f_id,f_hotspot_key,f_item_fingerprint,f_title_fingerprint,f_title,
                    f_primary_channel_item_id,f_source_channel_item_ids_json,f_heat_score_time,f_first_seen_time,
                    f_last_seen_time,f_heat_change,f_refresh_time) VALUES
                    (201,'h','h','h','hotspot',101,'[101,102,"00102"]','2026-10-12','2026-10-12','2026-10-12',7,1);
                """;
    }

    private Map<String, Object> platformParams() {
        var params = new HashMap<String, Object>();
        for (String key : List.of("platformKey", "accessRegion", "nsfw", "platformType", "catalogVisibility", "keyword", "healthStatus"))
            params.put(key, null);
        params.put("now", NOW); params.put("runSince", NOW.minusDays(1));
        params.put("itemSince", NOW.minusDays(7)); params.put("followSince", NOW.minusDays(7));
        params.put("limit", 1); params.put("offset", 0);
        return params;
    }

    static String sql(Class<?> mapper, String method, Map<String, Object> params) throws Exception {
        return sql(Path.of("src/main/resources/mapper", mapper.getSimpleName() + ".xml"), mapper, method, params);
    }

    static String sql(Path path, Class<?> mapper, String method, Map<String, Object> params) throws Exception {
        var config = new Configuration();
        try (var input = Files.newInputStream(path)) {
            new XMLMapperBuilder(input, config, path.toString(), config.getSqlFragments()).parse();
        }
        var bound = config.getMappedStatement(mapper.getName() + "." + method).getBoundSql(params);
        var metadata = config.newMetaObject(params);
        var parts = bound.getSql().split("\\?", -1);
        var result = new StringBuilder(parts[0]);
        for (int i = 0; i < bound.getParameterMappings().size(); i++) {
            String property = bound.getParameterMappings().get(i).getProperty();
            Object value = bound.hasAdditionalParameter(property) ? bound.getAdditionalParameter(property) : metadata.getValue(property);
            result.append(value == null ? "NULL" : value instanceof Number || value instanceof Boolean ? value
                    : "'" + value.toString().replace("'", "''") + "'").append(parts[i + 1]);
        }
        return result.toString();
    }

    private List<String> execute(String body) throws Exception {
        var process = new ProcessBuilder("docker", "exec", "-i", "pip-studio-postgres", "psql",
                "-U", "pip_studio", "-d", "pip_studio", "-X", "-v", "ON_ERROR_STOP=1", "-qAt", "-F", "\t")
                .redirectErrorStream(true).start();
        try {
            try (var input = process.getOutputStream()) {
                input.write(("BEGIN; SET LOCAL search_path=pg_temp; SET LOCAL statement_timeout='10s';\n"
                        + body + "\nROLLBACK;\n").getBytes(StandardCharsets.UTF_8));
            }
            assertThat(process.waitFor(30, TimeUnit.SECONDS)).isTrue();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertThat(process.exitValue()).as(output).isZero();
            return output.lines().filter(line -> !line.isBlank()).toList();
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
    }
}
