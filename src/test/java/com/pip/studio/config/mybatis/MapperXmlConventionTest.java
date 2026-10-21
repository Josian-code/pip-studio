package com.pip.studio.config.mybatis;

import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationCollectRecordMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationItemObservationMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationUserFollowMapper;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.reflection.ParamNameResolver;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 全项目手写 SQL 的 Mapper XML 契约测试。
 */
class MapperXmlConventionTest {

    private static final Path MAPPER_DIRECTORY = Path.of("src/main/resources/mapper");
    private static final List<Class<?>> XML_MAPPERS = List.of(
            TbHotspotItemMapper.class,
            TbInspirationChannelMapper.class,
            TbInspirationChannelItemMapper.class,
            TbInspirationCollectRecordMapper.class,
            TbInspirationItemObservationMapper.class,
            TbInspirationUserFollowMapper.class,
            TbJobMapper.class
    );
    private static final Set<String> SQL_ANNOTATIONS = Set.of(
            "org.apache.ibatis.annotations.Select",
            "org.apache.ibatis.annotations.Insert",
            "org.apache.ibatis.annotations.Update",
            "org.apache.ibatis.annotations.Delete",
            "org.apache.ibatis.annotations.SelectProvider",
            "org.apache.ibatis.annotations.InsertProvider",
            "org.apache.ibatis.annotations.UpdateProvider",
            "org.apache.ibatis.annotations.DeleteProvider"
    );

    @Test
    void customSqlIsOwnedByMapperXmlInsteadOfJavaAnnotations() {
        for (Class<?> mapperType : XML_MAPPERS) {
            for (Method method : mapperType.getDeclaredMethods()) {
                for (Annotation annotation : method.getDeclaredAnnotations()) {
                    assertThat(annotation.annotationType().getName())
                            .as(mapperType.getSimpleName() + "." + method.getName())
                            .isNotIn(SQL_ANNOTATIONS);
                }
            }
        }
    }

    @Test
    void javaMapperSourcesDoNotDeclareMybatisSqlAnnotations() throws Exception {
        Path mapperSourceRoot = Path.of("src/main/java/com/pip/studio/module");
        try (var paths = Files.walk(mapperSourceRoot)) {
            List<Path> mapperSources = paths
                    .filter(Files::isRegularFile)
                    .filter(path -> path.toString().contains("/mapper/"))
                    .filter(path -> path.toString().endsWith("Mapper.java"))
                    .toList();

            for (Path mapperSource : mapperSources) {
                String source = Files.readString(mapperSource);
                for (String annotationType : SQL_ANNOTATIONS) {
                    String simpleName = annotationType.substring(annotationType.lastIndexOf('.') + 1);
                    assertThat(source)
                            .as(mapperSource + " must keep custom SQL in resources/mapper XML")
                            .doesNotContain("@" + simpleName);
                }
            }
        }
    }

    @Test
    void mapperXmlFilesParseAndDeclareEveryCustomMethod() throws Exception {
        Configuration configuration = new Configuration();
        for (Class<?> mapperType : XML_MAPPERS) {
            Path mapperXml = MAPPER_DIRECTORY.resolve(mapperType.getSimpleName() + ".xml");
            assertThat(mapperXml).exists();
            try (InputStream inputStream = Files.newInputStream(mapperXml)) {
                XMLMapperBuilder builder = new XMLMapperBuilder(
                        inputStream,
                        configuration,
                        mapperXml.toString(),
                        configuration.getSqlFragments()
                );
                builder.parse();
            }
        }

        for (Class<?> mapperType : XML_MAPPERS) {
            for (Method method : mapperType.getDeclaredMethods()) {
                String statementId = mapperType.getName() + "." + method.getName();
                assertThat(configuration.hasStatement(statementId, false))
                        .as(statementId)
                        .isTrue();
            }
        }
    }

    @Test
    void governanceCountDeclaresAndBindsEveryParameterUsedBySharedWhereClause() throws Exception {
        Configuration configuration = new Configuration();
        Path mapperXml = MAPPER_DIRECTORY.resolve("TbInspirationChannelMapper.xml");
        try (InputStream inputStream = Files.newInputStream(mapperXml)) {
            new XMLMapperBuilder(
                    inputStream,
                    configuration,
                    mapperXml.toString(),
                    configuration.getSqlFragments()
            ).parse();
        }
        Method countMethod = Arrays.stream(TbInspirationChannelMapper.class.getDeclaredMethods())
                .filter(method -> "countGovernanceChannels".equals(method.getName()))
                .findFirst()
                .orElseThrow();

        assertThat(Arrays.stream(countMethod.getParameters())
                .map(parameter -> parameter.getAnnotation(Param.class))
                .filter(annotation -> annotation != null)
                .map(Param::value))
                .contains("channelId", "channelIds");

        Object parameters = new ParamNameResolver(configuration, countMethod).getNamedParams(new Object[]{
                null,
                List.of(11L),
                "",
                "",
                "",
                "",
                "",
                "",
                "",
                "",
                "",
                "",
                "",
                "",
                "",
                "",
                ""
        });
        String sql = configuration.getMappedStatement(
                        TbInspirationChannelMapper.class.getName() + ".countGovernanceChannels"
                )
                .getBoundSql(parameters)
                .getSql();

        assertThat(sql)
                .contains("SELECT COUNT(*)")
                .contains("AND c.f_id IN");
    }

    @Test
    void hotspotInsertKeepsPostgresqlJsonbTypeHandlers() throws Exception {
        String mapperXml = Files.readString(MAPPER_DIRECTORY.resolve("TbHotspotItemMapper.xml"));
        String typeHandler = "com.pip.studio.config.mybatis.handler.PostgresJsonbTypeHandler";

        assertThat(mapperXml)
                .contains("#{sourceChannelItemIdsJson,typeHandler=" + typeHandler + "}")
                .contains("#{mergeEvidenceJson,typeHandler=" + typeHandler + "}");
    }

    @Test
    void imageSubscriptionTimelineUsesIndexedCursorWithoutJsonbExpansion() throws Exception {
        Configuration configuration = new Configuration();
        Path mapperXml = MAPPER_DIRECTORY.resolve("TbInspirationChannelItemMapper.xml");
        try (InputStream inputStream = Files.newInputStream(mapperXml)) {
            new XMLMapperBuilder(
                    inputStream,
                    configuration,
                    mapperXml.toString(),
                    configuration.getSqlFragments()
            ).parse();
        }

        var statement = configuration.getMappedStatement(
                TbInspirationChannelItemMapper.class.getName() + ".listSubscriptionTimeline"
        );
        String imageSql = statement.getBoundSql(Map.of(
                "workspaceId", 10L,
                "userId", 20L,
                "inspirationType", "image",
                "cursorFeedTime", LocalDateTime.of(2026, 7, 22, 12, 0),
                "cursorItemId", 9000L,
                "limit", 40
        )).getSql();
        String articleSql = statement.getBoundSql(Map.of(
                "workspaceId", 10L,
                "userId", 20L,
                "inspirationType", "article",
                "limit", 40
        )).getSql();

        assertThat(imageSql)
                .contains("AND f.f_inspiration_type = ?")
                .contains("AND (i.f_feed_time, i.f_id) < (?, ?)")
                .contains("ORDER BY i.f_feed_time DESC, i.f_id DESC")
                .doesNotContain("jsonb_array_elements");
        assertThat(articleSql).doesNotContain("jsonb_array_elements");
    }

    @Test
    void globalHeatSqlExpandsReusableChannelConditionsOutsideCdata() throws Exception {
        Configuration configuration = new Configuration();
        Path mapperXml = MAPPER_DIRECTORY.resolve("TbHotspotItemMapper.xml");
        try (InputStream inputStream = Files.newInputStream(mapperXml)) {
            new XMLMapperBuilder(
                    inputStream,
                    configuration,
                    mapperXml.toString(),
                    configuration.getSqlFragments()
            ).parse();
        }

        String sql = configuration.getMappedStatement(
                        TbHotspotItemMapper.class.getName() + ".recalculateGlobalHeat"
                )
                .getBoundSql(Map.of(
                        "cutoffTime", LocalDateTime.of(2026, 7, 15, 0, 0),
                        "calculatedAt", LocalDateTime.of(2026, 7, 22, 18, 0),
                        "heatVersion", "heat-v8"
                ))
                .getSql();

        assertThat(sql)
                .doesNotContain("<include")
                .doesNotContain("final.rank_delta >= 10")
                .doesNotContain("final.rank_delta >= 3")
                .doesNotContain("final.rank_delta <= -3")
                .contains("AND c.f_hotlist_enabled = true")
                .contains("AND c.f_entry_type = 'executable_channel'")
                .contains("ranked_values AS MATERIALIZED")
                .contains("ORDER BY hotspot.f_id")
                .contains("FOR UPDATE OF hotspot SKIP LOCKED")
                .contains("JOIN locked_targets target");
    }

    @Test
    void incrementalHeatAndRankSqlKeepRecoveryPathsNarrow() throws Exception {
        Configuration configuration = new Configuration();
        for (String mapperName : List.of(
                "TbHotspotItemMapper.xml",
                "TbInspirationChannelItemMapper.xml",
                "TbInspirationItemObservationMapper.xml"
        )) {
            Path mapperXml = MAPPER_DIRECTORY.resolve(mapperName);
            try (InputStream inputStream = Files.newInputStream(mapperXml)) {
                new XMLMapperBuilder(
                        inputStream,
                        configuration,
                        mapperXml.toString(),
                        configuration.getSqlFragments()
                ).parse();
            }
        }

        String candidates = configuration.getMappedStatement(
                        TbHotspotItemMapper.class.getName() + ".listHeatRecalculationCandidates"
                )
                .getBoundSql(Map.of(
                        "cutoffTime", LocalDateTime.of(2026, 7, 15, 0, 0),
                        "limit", 500
                ))
                .getSql();
        String ranks = configuration.getMappedStatement(
                        TbInspirationItemObservationMapper.class.getName() + ".materializeHeatRanks"
                )
                .getBoundSql(Map.of(
                        "windowStart", LocalDateTime.of(2026, 7, 22, 18, 0),
                        "windowEnd", LocalDateTime.of(2026, 7, 22, 18, 5)
                ))
                .getSql();

        assertThat(candidates)
                .contains("h.f_refresh_time = 1")
                .doesNotContain("heatVersion");
        assertThat(ranks)
                .contains("f_heat_rank_no IS DISTINCT FROM")
                .doesNotContain("observation.f_heat_rank_no = 0");

        String latestHeatObservations = configuration.getMappedStatement(
                        TbInspirationItemObservationMapper.class.getName() + ".listLatestHeatObservations"
                )
                .getBoundSql(Map.of(
                        "channelItemIds", List.of(101L, 102L),
                        "cutoffDate", java.time.LocalDate.of(2026, 7, 15),
                        "capturedBefore", LocalDateTime.of(2026, 7, 22, 18, 0)
                ))
                .getSql();
        assertThat(latestHeatObservations)
                .contains("SELECT DISTINCT requested.channel_item_id")
                .contains("CROSS JOIN LATERAL")
                .contains("ORDER BY observation.f_captured_time DESC, observation.f_id DESC")
                .contains("LIMIT 2")
                .contains("observation.f_observation_date >= ?")
                .contains("observation.f_captured_time < ?")
                .doesNotContain("ROW_NUMBER() OVER");

        String sourceItems = configuration.getMappedStatement(
                        TbInspirationChannelItemMapper.class.getName() + ".listHeatRecalculationItems"
                )
                .getBoundSql(Map.of(
                        "channelIds", List.of(11L),
                        "candidateItemIds", List.of(101L),
                        "cutoffTime", LocalDateTime.of(2026, 7, 15, 0, 0),
                        "calculatedAt", LocalDateTime.of(2026, 7, 22, 18, 0)
                ))
                .getSql();
        assertThat(sourceItems)
                .contains("i.f_expire_time > ?")
                .contains("i.f_presence_status IN ('off_board', 'stale')")
                .contains("i.f_heat_score > 0")
                .contains("OR i.f_id IN");
    }

    @Test
    void hotspotSearchSqlRanksTitleBeforeSummaryAndHeat() throws Exception {
        Configuration configuration = new Configuration();
        Path mapperXml = MAPPER_DIRECTORY.resolve("TbHotspotItemMapper.xml");
        try (InputStream inputStream = Files.newInputStream(mapperXml)) {
            new XMLMapperBuilder(
                    inputStream,
                    configuration,
                    mapperXml.toString(),
                    configuration.getSqlFragments()
            ).parse();
        }

        String globalSql = configuration.getMappedStatement(
                        TbHotspotItemMapper.class.getName() + ".listGlobalSearchHotspots"
                )
                .getBoundSql(Map.of(
                        "keyword", "人工智能",
                        "industryKey", "",
                        "cutoffTime", LocalDateTime.of(2026, 7, 16, 0, 0),
                        "limit", 30,
                        "offset", 0
                ))
                .getSql();
        String channelSql = configuration.getMappedStatement(
                        TbHotspotItemMapper.class.getName() + ".listChannelHotspots"
                )
                .getBoundSql(Map.of(
                        "keyword", "人工智能",
                        "industryKey", "",
                        "cutoffTime", LocalDateTime.of(2026, 7, 16, 0, 0),
                        "followed", false,
                        "limit", 30,
                        "offset", 0
                ))
                .getSql();

        assertThat(globalSql)
                .contains("THEN 100")
                .contains("THEN 90")
                .contains("THEN 80")
                .contains("similarity(COALESCE(h.f_title, ''), ?)")
                .contains("THEN 40")
                .contains("search_rank DESC")
                .contains("h.f_heat_score DESC NULLS LAST");
        assertThat(globalSql.indexOf("search_rank DESC"))
                .isLessThan(globalSql.indexOf("h.f_heat_score DESC NULLS LAST"));
        assertThat(channelSql)
                .contains("similarity(COALESCE(ci.f_title, ''), ?)")
                .contains("MAX(search_rank) AS search_rank")
                .contains("a.search_rank DESC")
                .contains("a.heat_score DESC NULLS LAST");
        assertThat(channelSql.indexOf("a.search_rank DESC"))
                .isLessThan(channelSql.indexOf("a.heat_score DESC NULLS LAST"));
    }

    @Test
    void channelHeatScoreSortUsesUnifiedHeatScoreAndKeepsHistoricalFactsPageable() throws Exception {
        String mapperXml = Files.readString(MAPPER_DIRECTORY.resolve("TbHotspotItemMapper.xml"));
        int start = mapperXml.indexOf("<select id=\"listChannelHotspots\"");
        int end = mapperXml.indexOf("</select>", start);

        assertThat(start).isGreaterThanOrEqualTo(0);
        assertThat(end).isGreaterThan(start);
        assertThat(mapperXml.substring(start, end))
                .contains("a.heat_score DESC NULLS LAST")
                .contains("<include refid=\"channelFactRowsCte\"/>")
                .doesNotContain("FROM snapshot_rows")
                .doesNotContain("ci.f_current_rank_no")
                .doesNotContain("h.f_source_channel_item_ids_json")
                .doesNotContain("CASE WHEN a.best_rank IS NULL THEN 1 ELSE 0 END ASC")
                .doesNotContain("CASE WHEN a.best_rank IS NULL THEN h.f_heat_score END DESC NULLS LAST");
        assertThat(mapperXml)
                .contains("ci.f_last_seen_time &gt;= #{cutoffTime}")
                .contains("ci.f_presence_status IN ('active', 'off_board', 'stale')")
                .contains("COALESCE(h.f_heat_score, ci.f_heat_score) AS heat_score")
                .contains("latest_observation.f_hotspot_item_id")
                .doesNotContain("current_observation")
                .doesNotContain("selected.last_snapshot_collect_record_id");
    }
}
