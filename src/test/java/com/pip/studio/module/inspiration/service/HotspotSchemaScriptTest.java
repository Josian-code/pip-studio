package com.pip.studio.module.inspiration.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 19 号重构计划的最终十表数据库契约。
 */
class HotspotSchemaScriptTest {

    /**
     * 18、19 号文档冻结的最终十张热点业务表。
     */
    private static final Set<String> TARGET_TABLES = Set.of(
            "tb_inspiration_platform",
            "tb_inspiration_channel",
            "tb_inspiration_channel_item",
            "tb_hotspot_item",
            "tb_inspiration_collect_record",
            "tb_inspiration_item_observation",
            "tb_inspiration_industry",
            "tb_inspiration_industry_relation",
            "tb_inspiration_config_profile",
            "tb_inspiration_user_follow"
    );

    /**
     * 20 号方案允许增加、但不计入十张业务表的最小技术状态表。
     */
    private static final Set<String> TECHNICAL_TABLES = Set.of(
            "tb_inspiration_websub_subscription"
    );

    /**
     * 重构后只允许清理、不得重新创建的历史热点表。
     */
    private static final Set<String> REMOVED_TABLES = Set.of(
            "tb_hotspot_platform",
            "tb_hotspot_channel",
            "tb_hotspot_channel_item",
            "tb_hotspot_collect_record",
            "tb_hotspot_observation",
            "tb_hotspot_industry",
            "tb_hotspot_item_industry",
            "tb_inspiration_source_follow",
            "tb_inspiration_user_source_state",
            "tb_inspiration_content_item",
            "tb_inspiration_ingest_record",
            "tb_hotspot_worker_device",
            "tb_hotspot_topic",
            "tb_hotspot_topic_item",
            "tb_hotspot_enrichment",
            "tb_hotspot_user_expansion"
    );

    @Test
    void inspirationSqlDirectoryContainsCanonicalSchemaAndSeedShards() throws Exception {
        Set<String> fileNames;
        try (var files = Files.list(Path.of("sql/inspiration"))) {
            fileNames = files
                    .filter(Files::isRegularFile)
                    .map(path -> path.getFileName().toString())
                    .collect(Collectors.toSet());
        }

        assertThat(fileNames).containsExactlyInAnyOrder(
                "01_schema.sql",
                "02_platform.sql",
                "03_platform_logo.sql",
                "04_channel_hotlist.sql",
                "05_channel_subscription.sql",
                "06_channel_template.sql",
                "07_init_data.sql",
                "08_incremental.sql"
        );
        assertThat(Path.of("sql/inspiration/catalog")).doesNotExist();
    }

    @Test
    void newAndExistingDatabasesInstallTheSameDiscoveryDirectory() throws Exception {
        String migration = Files.readString(Path.of("sql/inspiration/08_incremental.sql"));
        String schema = schemaSql();
        String initData = Files.readString(Path.of("sql/inspiration/07_init_data.sql"));
        for (String view : Set.of("v_inspiration_discovery_topic", "v_inspiration_discovery_channel_topic")) {
            int start = schema.indexOf("CREATE OR REPLACE VIEW " + view + " AS");
            assertThat(start).isNotNegative();
            assertThat(migration).contains(schema.substring(start, schema.indexOf(';', start) + 1));
        }
        // Existing databases still need the backfill. Fresh databases load the reviewed
        // topics directly from the catalog without replaying an older list of channel IDs.
        assertThat(migration).contains("WITH reviewed(topic_key, channel_ids) AS",
                "jsonb_build_object('discoveryTopic', a.topic_key)");
        assertThat(initData).doesNotContain("WITH reviewed(topic_key, channel_ids) AS");
        for (String file : Set.of("05_channel_subscription.sql", "06_channel_template.sql")) {
            assertThat(Files.readString(Path.of("sql/inspiration", file)))
                    .contains("\"discoveryTopic\":")
                    .doesNotContain("\"templateInstance\":true", "\"workspacePrivate\":true", "\"collectionRuntime\":");
        }
    }

    @Test
    void personalSubscriptionUpgradePreservesExistingFollows() throws Exception {
        String migration = Files.readString(Path.of("sql/inspiration/08_incremental.sql"));
        assertThat(migration).contains("ALTER TABLE tb_inspiration_user_follow",
                "ADD COLUMN IF NOT EXISTS f_custom_title", "ADD COLUMN IF NOT EXISTS f_category",
                "ADD COLUMN IF NOT EXISTS f_is_private", "ADD COLUMN IF NOT EXISTS f_hide_from_timeline");
        assertThat(migration.substring(0, migration.indexOf("COMMIT;")).toUpperCase(java.util.Locale.ROOT))
                .doesNotContain("DROP TABLE", "DELETE FROM", "TRUNCATE", "INSERT INTO", "UPDATE TB_");
    }

    @Test
    void initDataPublishesVersionedAdminBatchPolicyWithoutOverwritingManagedProfiles() throws Exception {
        String initData = Files.readString(Path.of("sql/inspiration/07_init_data.sql"));

        assertThat(initData)
                .contains("'collection-v3'")
                .contains("\"adminBatchGovernance\"")
                .contains("f_change_reason = 'system_default'")
                .contains("NOT (f_config_json ? 'adminBatchGovernance')")
                .contains("f_previous_config_id")
                .contains("f_status = 'archived'")
                .contains("ON CONFLICT DO NOTHING");
    }

    @Test
    void schemaCreatesExactlyTenBusinessTablesAndDeclaredTechnicalTables() throws Exception {
        String schemaSql = schemaSql();
        Set<String> expectedTables = new HashSet<>(TARGET_TABLES);
        expectedTables.addAll(TECHNICAL_TABLES);

        assertThat(createTableNames(schemaSql)).containsExactlyInAnyOrderElementsOf(expectedTables);
        REMOVED_TABLES.forEach(table -> assertThat(schemaSql)
                .as(table + " must not be recreated")
                .doesNotContain("CREATE TABLE " + table + " ("));
    }

    @Test
    void schemaDoesNotUseForeignKeysChecksTriggersOrViews() throws Exception {
        String schemaSql = schemaSql().toUpperCase(Locale.ROOT);

        assertThat(schemaSql)
                .doesNotContain("FOREIGN KEY")
                .doesNotContain("REFERENCES")
                .doesNotContain(" CHECK (")
                .doesNotContain("CREATE TRIGGER")
                .doesNotContain("CREATE VIEW")
                .doesNotContain("CREATE MATERIALIZED VIEW");
    }

    @Test
    void platformOwnsMasterDataAndChannelOwnsBusinessAndCollectionSemantics() throws Exception {
        String schemaSql = schemaSql();
        String platform = tableDefinition(schemaSql, "tb_inspiration_platform");
        String channel = tableDefinition(schemaSql, "tb_inspiration_channel");

        assertThat(platform)
                .contains("f_platform_key")
                .contains("f_platform_name")
                .contains("f_logo_source_url")
                .contains("f_logo_storage_key")
                .contains("f_catalog_visible")
                .doesNotContain("f_subscription_type_keys")
                .doesNotContain("f_collect_mode")
                .doesNotContain("f_last_collect_record_id")
                .doesNotContain("f_default_region")
                .doesNotContain("f_default_language")
                .doesNotContain("f_default_timezone");

        assertThat(channel)
                .contains("f_source_scope")
                .contains("f_workspace_id")
                .contains("f_creator_user_id")
                .contains("f_platform_id")
                .contains("f_source_kind")
                .contains("f_hotlist_enabled")
                .contains("f_subscription_enabled")
                .contains("f_recommended_inspiration_type")
                .contains("f_entry_type")
                .contains("f_is_primary_hotlist")
                .contains("f_template_channel_id")
                .contains("f_template_version")
                .contains("f_instance_parameter_hash")
                .contains("f_hotlist_catalog_visible")
                .contains("f_subscription_catalog_visible")
                .contains("f_followable")
                .contains("f_collect_policy")
                .contains("f_collect_mode")
                .contains("f_adapter_code")
                .contains("f_auth_mode")
                .contains("f_fetch_checkpoint_json")
                .contains("f_last_collect_record_id")
                .contains("f_last_snapshot_collect_record_id")
                .contains("f_next_collect_time")
                .contains("f_manual_required")
                .doesNotContain("f_channel_scene")
                .doesNotContain("f_content_role")
                .doesNotContain("f_catalog_visible")
                .doesNotContain("f_inspiration_type")
                .doesNotContain("f_catalog_category_key")
                .doesNotContain("f_backoff_until")
                .doesNotContain("f_consecutive_fail_count")
                .doesNotContain("f_health_status");

        assertThat(schemaSql)
                .contains("ux_tb_inspiration_platform_key")
                .contains("ux_tb_inspiration_channel_system_key")
                .contains("ux_tb_inspiration_channel_workspace_url")
                .contains("ux_tb_inspiration_channel_system_subscription_url")
                .contains("ux_tb_inspiration_channel_primary_hotlist")
                .contains("ux_tb_inspiration_channel_template_instance")
                .contains("idx_tb_inspiration_channel_schedule")
                .contains("idx_tb_inspiration_channel_subscription_catalog")
                .contains("idx_tb_inspiration_channel_catalog");
    }

    @Test
    void channelItemIsTheSharedDeduplicatedFactForHotlistsAndSubscriptions() throws Exception {
        String schemaSql = schemaSql();
        String channelItem = tableDefinition(schemaSql, "tb_inspiration_channel_item");

        assertThat(channelItem)
                .contains("f_channel_id")
                .contains("f_workspace_id")
                .contains("f_channel_item_key")
                .contains("f_content_fingerprint")
                .contains("f_content_body")
                .contains("f_content_storage_key")
                .contains("f_source_url")
                .contains("f_canonical_url")
                .contains("f_cover_source_url")
                .contains("f_cover_storage_key")
                .contains("f_media_json")
                .contains("f_feed_time")
                .contains("f_current_rank_no")
                .contains("f_heat_available")
                .contains("f_expire_time")
                .doesNotContain("f_recommend_status")
                .doesNotContain("f_recommend_weight")
                .doesNotContain("f_retention_mode")
                .doesNotContain("f_hotspot_item_id")
                .doesNotContain("f_collect_record_id");

        assertThat(schemaSql)
                .contains("ux_tb_inspiration_channel_item_key")
                .contains("idx_tb_inspiration_channel_item_feed")
                .contains("idx_tb_inspiration_channel_item_workspace_feed")
                .contains("idx_tb_inspiration_channel_item_rank")
                .contains("idx_tb_inspiration_channel_item_expire")
                .doesNotContain("idx_tb_inspiration_channel_item_recommend");
    }

    @Test
    void normalizedHotspotOnlyKeepsCrossChannelDisplayState() throws Exception {
        String hotspot = tableDefinition(schemaSql(), "tb_hotspot_item");

        assertThat(hotspot)
                .contains("f_hotspot_key")
                .contains("f_item_fingerprint")
                .contains("f_primary_channel_item_id")
                .contains("f_source_channel_item_ids_json")
                .contains("f_heat_score")
                .contains("f_heat_change")
                .contains("f_channel_coverage_count")
                .contains("f_platform_coverage_count")
                .contains("f_trend_status")
                .contains("f_display_status")
                .doesNotContain("f_evidence_score")
                .doesNotContain("f_workspace_id")
                .doesNotContain("f_channel_id")
                .doesNotContain("f_collect_record_id");
    }

    @Test
    void schemaAndInitDataOwnTheCompleteUnifiedHeatContract() throws Exception {
        String schemaSql = schemaSql().toLowerCase(Locale.ROOT);
        String initDataSql = bootstrapSql().toLowerCase(Locale.ROOT);

        assertThat(schemaSql)
                .contains("f_heat_weight numeric(8, 4) not null default 1.0000")
                .contains("f_heat_change numeric(20, 4) not null default 0")
                .contains("idx_tb_hotspot_item_heat_change")
                .doesNotContain("f_evidence_score")
                .doesNotContain("idx_tb_hotspot_item_evidence");
        assertThat(initDataSql)
                .contains("'heat', 'heat'")
                .contains("\"field\":\"heatscore\"")
                .contains("\"sourcerange\":[0,80]")
                .contains("\"globalrange\":[0,250]")
                .contains("\"rankcomponent\":\"r=0.70*exp(-0.08*(rank-1))+0.30*max(0,(30-rank)/29)\"")
                .contains("\"formula\":\"sourcescore=80*r*clamp(platformweight*channelweight,0,1)\"")
                .contains("\"missingrank\":\"returned_position\"")
                .contains("\"platformaggregation\":\"best_channel_per_distinct_platform\"")
                .contains("\"sameplatformmultiplechannelsbonus\":false")
                .contains("\"formula\":\"globalscore=sum(s[i]*0.6^(i-1))\"")
                .contains("\"metricpercentile\"")
                .doesNotContain("baseheat")
                .contains("\"heatcredibility\"")
                .contains("\"history\":{\"observationfield\":\"f_heat_score\",\"singlescorefamily\":true}");
    }

    @Test
    void xueqiuKeepsOnlyItsVerifiedPostFeedAsHotlist() throws Exception {
        String initDataSql = Files.readString(
                Path.of("tools/data/hotspot-channel-reference-compiler.sql")
        ).toLowerCase(Locale.ROOT);
        String generator = Files.readString(Path.of("tools/hotspot-reference-seed-generator.mjs"))
                .toLowerCase(Locale.ROOT);

        assertThat(initDataSql)
                .contains("xueqiu-curated-hotlists-v2")
                .contains("platform.f_platform_key = 'xueqiu'")
                .contains("channel.f_channel_key <> 'xueqiu-hot-posts'")
                .contains("channel.f_channel_key = 'xueqiu-hot-posts'")
                .contains("'custom', false, false, 'executable_channel'")
                .contains("'manual', 'adapter', 'xueqiu_hotstock'")
                .contains("xueqiu_hotlist_count <> 1")
                .contains("xueqiu_hotlist_keys <> 'xueqiu-hot-posts'")
                .doesNotContain("source_channel_not_hotlist");
        assertThat(generator)
                .contains("const xueqiu_hotlist_inventory_keys = new set([\n"
                        + "  \"hotlist:xueqiu:hot-posts\",\n"
                        + "]);")
                .contains("hotlistenabledfor(grouprecords)")
                .contains("xueqiu-curated-hotlists-v2")
                .contains("channel.f_channel_key <> 'xueqiu-hot-posts'");
    }

    @Test
    void collectRecordUsesJobAsExecutionIdentityAndCombinesQualityAndRisk() throws Exception {
        String schemaSql = schemaSql();
        String record = tableDefinition(schemaSql, "tb_inspiration_collect_record");

        assertThat(record)
                .contains("f_channel_id")
                .contains("f_workspace_id")
                .contains("f_job_id")
                .contains("f_execution_snapshot_json")
                .contains("f_input_checkpoint_json")
                .contains("f_output_checkpoint_json")
                .contains("f_trigger_type")
                .contains("f_record_type")
                .contains("f_snapshot_authoritative")
                .contains("f_valid_count")
                .contains("f_unchanged_count")
                .contains("f_observation_count")
                .contains("f_quality_score")
                .contains("f_risk_type")
                .contains("f_risk_level")
                .contains("f_next_action")
                .contains("f_diagnostic_json")
                .doesNotContain("f_record_key")
                .doesNotContain("f_channel_key")
                .doesNotContain("f_health_status");

        assertThat(schemaSql).contains("ux_tb_inspiration_collect_record_job");
    }

    @Test
    void observationLinksEachCollectionHitAndCarriesOnlyHotlistTrendFields() throws Exception {
        String schemaSql = schemaSql();
        String observation = tableDefinition(schemaSql, "tb_inspiration_item_observation");

        assertThat(observation)
                .contains("f_observation_date")
                .contains("f_collect_record_id")
                .contains("f_channel_item_id")
                .contains("f_hotspot_item_id")
                .contains("f_captured_time")
                .contains("f_hit_in_record")
                .contains("f_rank_no")
                .contains("f_heat_rank_no")
                .contains("f_heat_score")
                .contains("f_observation_status")
                .contains("f_tracking_tier")
                .doesNotContain("f_channel_heat")
                .doesNotContain("f_estimated_heat")
                .doesNotContain("f_hotspot_heat")
                .doesNotContain("f_bucket_time")
                .doesNotContain("f_heat_profile_version")
                .doesNotContain("f_deleted");

        assertThat(schemaSql)
                .contains("PARTITION BY RANGE (f_observation_date)")
                .contains("fn_inspiration_ensure_item_observation_partition")
                .contains("idx_tb_inspiration_item_observation_record")
                .contains("存在状态：active、off_board、stale、expired、suppressed、deleted、retracted")
                .contains("热榜观测状态：observed、off_board、stale、expired、deleted、retracted");
    }

    @Test
    void industryRelationSupportsChannelFactsAndNormalizedHotspots() throws Exception {
        String schemaSql = schemaSql();
        String industry = tableDefinition(schemaSql, "tb_inspiration_industry");
        String relation = tableDefinition(schemaSql, "tb_inspiration_industry_relation");

        assertThat(industry)
                .contains("f_classification_scope")
                .contains("f_industry_key")
                .contains("f_parent_id")
                .contains("f_path_key")
                .contains("f_keyword_json")
                .contains("f_negative_keyword_json")
                .contains("f_ambiguous_terms_json");
        assertThat(relation)
                .contains("f_target_type")
                .contains("f_target_id")
                .contains("f_target_fingerprint")
                .contains("f_industry_id")
                .contains("f_match_type")
                .contains("f_corrected_time")
                .doesNotContain("f_item_id")
                .doesNotContain("f_industry_key");
        assertThat(schemaSql)
                .contains("平台、渠道、渠道内容或归一化热点与分类字典的统一关系表")
                .contains("ux_tb_inspiration_industry_relation_pair")
                .contains("ux_tb_inspiration_industry_relation_primary");
    }

    @Test
    void industryMapperUsesTheSchemaPrimaryFlagColumn() throws Exception {
        String mapperXml = Files.readString(
                Path.of("src/main/resources/mapper/TbInspirationIndustryRelationMapper.xml")
        ).toLowerCase(Locale.ROOT);

        assertThat(mapperXml).contains("f_is_primary");
        assertThat(Pattern.compile("\\bf_primary\\b").matcher(mapperXml).find()).isFalse();
    }

    @Test
    void configAndUserFollowCompleteBusinessModelWithoutDuplicateStateTables() throws Exception {
        String schemaSql = schemaSql();
        String initSql = Files.readString(Path.of("sql/inspiration/07_init_data.sql"));
        String config = tableDefinition(schemaSql, "tb_inspiration_config_profile");
        String follow = tableDefinition(schemaSql, "tb_inspiration_user_follow");

        assertThat(config)
                .contains("f_config_type")
                .contains("f_scope_type")
                .contains("f_scope_key")
                .contains("f_config_version")
                .contains("f_config_hash")
                .contains("f_base_config_id")
                .contains("f_previous_config_id")
                .contains("f_published_time");
        assertThat(initSql)
                .contains("'collection'")
                .contains("'dedup'")
                .contains("'heat'")
                .contains("'industry'")
                .contains("'quality'")
                .contains("'retention'")
                .contains("'subscription'");

        assertThat(follow)
                .contains("f_workspace_id")
                .contains("f_user_id")
                .contains("f_follow_scene")
                .contains("f_target_type")
                .contains("f_target_id")
                .contains("f_inspiration_type")
                .contains("f_follow_status")
                .contains("f_activation_plan_id varchar(64) not null default 'none'")
                .contains("f_pinned")
                .contains("f_sort_weight")
                .contains("f_last_read_channel_item_id")
                .contains("f_last_read_feed_time")
                .doesNotContain("f_source_url")
                .doesNotContain("f_refresh_interval_seconds");
        assertThat(schemaSql)
                .contains("ux_tb_inspiration_user_follow_target")
                .contains("idx_tb_inspiration_user_follow_menu")
                .contains("idx_tb_inspiration_user_follow_activation_plan");
        assertThat(schemaSql)
                .containsPattern(
                        "(?s)CREATE UNIQUE INDEX ux_tb_inspiration_user_follow_target"
                                + ".*?f_follow_scene.*?f_target_type.*?f_target_id"
                );
    }

    @Test
    void platformChannelCatalogIsIsolatedFromOtherInitializationData() throws Exception {
        String initSql = Files.readString(Path.of("sql/inspiration/07_init_data.sql"));
        String catalogSql = catalogSql();

        assertThat(initSql)
                .doesNotContain("BEGIN GENERATED HOTSPOT REFERENCE CATALOG")
                .doesNotContain("BEGIN GENERATED FOLO RSSHUB ROUTE CATALOG")
                .doesNotContain("BEGIN GENERATED PLATFORM LOGO CATALOG")
                .contains("INSERT INTO tb_inspiration_industry")
                .contains("INSERT INTO tb_inspiration_industry_relation")
                .contains("INSERT INTO tb_inspiration_config_profile")
                .doesNotContain("INSERT INTO tb_inspiration_channel")
                .contains("UPDATE tb_inspiration_channel", "f_recovery_status = 'pending_operator'",
                        "f_entry_type = 'executable_channel'");
        assertThat(modifiedTables(initSql)).containsExactlyInAnyOrder(
                "tb_inspiration_industry",
                "tb_inspiration_industry_relation",
                "tb_inspiration_config_profile",
                "tb_inspiration_channel"
        );
        assertThat(catalogSql)
                .contains("BEGIN GENERATED PLATFORM LOGO CATALOG")
                .contains("'weibo-hot'")
                .contains("f_hotlist_catalog_visible")
                .doesNotContain("'weibo-news'")
                .contains("'rsshub-")
                .contains("'direct-")
                .doesNotContain("tb_inspiration_industry_relation")
                .doesNotContain("tb_inspiration_user_follow")
                .doesNotContain("tb_inspiration_channel_item")
                .doesNotContain("tb_hotspot_item");
        assertThat(modifiedTables(catalogSql)).containsExactlyInAnyOrder(
                "tb_inspiration_platform",
                "tb_inspiration_channel"
        );
    }

    @Test
    void catalogSeedsOnlyInsertAndLogosOnlyFillMissingValues() throws Exception {
        String platformSql = Files.readString(Path.of("sql/inspiration/02_platform.sql")).toLowerCase(Locale.ROOT);
        String channelSql = Files.readString(Path.of("sql/inspiration/04_channel_hotlist.sql"))
                + Files.readString(Path.of("sql/inspiration/05_channel_subscription.sql"))
                + Files.readString(Path.of("sql/inspiration/06_channel_template.sql"));
        String logoSql = Files.readString(Path.of("sql/inspiration/03_platform_logo.sql")).toLowerCase(Locale.ROOT);

        assertThat(platformSql)
                .contains("do nothing")
                .doesNotContain("do update")
                .doesNotContain("delete from tb_inspiration_platform");
        assertThat(channelSql.toLowerCase(Locale.ROOT))
                .contains("do nothing")
                .doesNotContain("do update")
                .doesNotContain("delete from tb_inspiration_channel");
        assertThat(logoSql)
                .doesNotContain("do update")
                .contains("coalesce(nullif(btrim(target.f_logo_source_url), ''), '') = ''")
                .contains("coalesce(nullif(btrim(target.f_logo_storage_key), ''), '') = ''");
    }

    @Test
    void webSubStateIsASeparateTechnicalLeaseTable() throws Exception {
        String schemaSql = schemaSql();
        String webSub = tableDefinition(schemaSql, "tb_inspiration_websub_subscription");

        assertThat(webSub)
                .contains("f_channel_id")
                .contains("f_hub_url_hash")
                .contains("f_topic_url_hash")
                .contains("f_callback_key")
                .contains("f_secret_ref")
                .contains("f_lease_expires_at")
                .contains("f_renew_at")
                .contains("f_next_action_time")
                .contains("f_diagnostic_json")
                .doesNotContain("f_workspace_id")
                .doesNotContain("f_channel_item_id")
                .doesNotContain("f_collect_record_id");
        assertThat(schemaSql)
                .contains("ux_tb_inspiration_websub_effective_subscription")
                .contains("idx_tb_inspiration_websub_due_action")
                .contains("idx_tb_inspiration_websub_lease");
    }

    @Test
    void systemSchemaCheckUsesTheFinalTenTableContract() throws Exception {
        String systemCheckSql = Files.readString(Path.of("sql/system/01_schema.sql"));
        String codeTables = valuesClause(systemCheckSql, "code_tables");
        String tenantTables = valuesClause(systemCheckSql, "required_tenant_tables");

        TARGET_TABLES.forEach(table -> assertThat(codeTables)
                .as(table + " must be checked by the system schema audit")
                .contains("'" + table + "'"));
        TECHNICAL_TABLES.forEach(table -> assertThat(codeTables)
                .as(table + " must be checked by the system schema audit")
                .contains("'" + table + "'"));
        REMOVED_TABLES.forEach(table -> assertThat(codeTables)
                .as(table + " must not remain in the system schema audit")
                .doesNotContain("'" + table + "'"));
        assertThat(tenantTables)
                .as("normalized hotspots are global cross-channel facts")
                .doesNotContain("'tb_hotspot_item'");
        assertThat(systemCheckSql)
                .as("partition children inherit the parent schema and are not independent business tables")
                .contains("FROM pg_inherits inherited");
    }

    private String schemaSql() throws Exception {
        return Files.readString(Path.of("sql/inspiration/01_schema.sql"));
    }

    private String catalogSql() throws Exception {
        return Files.readString(Path.of("sql/inspiration/02_platform.sql"))
                + System.lineSeparator()
                + Files.readString(Path.of("sql/inspiration/03_platform_logo.sql"))
                + System.lineSeparator()
                + Files.readString(Path.of("sql/inspiration/04_channel_hotlist.sql"))
                + System.lineSeparator()
                + Files.readString(Path.of("sql/inspiration/05_channel_subscription.sql"))
                + System.lineSeparator()
                + Files.readString(Path.of("sql/inspiration/06_channel_template.sql"));
    }

    private String bootstrapSql() throws Exception {
        return catalogSql()
                + System.lineSeparator()
                + Files.readString(Path.of("sql/inspiration/07_init_data.sql"));
    }

    private Set<String> modifiedTables(String sql) {
        return Pattern.compile(
                        "(?im)^\\s*(?:INSERT\\s+INTO|UPDATE|DELETE\\s+FROM)\\s+(tb_[a-z0-9_]+)"
                )
                .matcher(sql)
                .results()
                .map(match -> match.group(1).toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
    }

    private Set<String> createTableNames(String schemaSql) {
        return Pattern.compile("(?m)^CREATE TABLE ([a-z0-9_]+)")
                .matcher(schemaSql)
                .results()
                .map(match -> match.group(1))
                .collect(Collectors.toSet());
    }

    private String tableDefinition(String schemaSql, String tableName) {
        String marker = "CREATE TABLE " + tableName + " (";
        int start = schemaSql.indexOf(marker);
        assertThat(start).as("table %s should exist", tableName).isNotNegative();
        int regularEnd = schemaSql.indexOf("\n);", start);
        int partitionedEnd = schemaSql.indexOf("\n) PARTITION BY", start);
        int end = partitionedEnd >= 0 && (regularEnd < 0 || partitionedEnd < regularEnd)
                ? partitionedEnd
                : regularEnd;
        assertThat(end).as("table %s should end with );", tableName).isGreaterThan(start);
        return schemaSql.substring(start, end).toLowerCase(Locale.ROOT);
    }

    private String valuesClause(String sql, String cteName) {
        String marker = cteName + "(table_name) AS (";
        int start = sql.indexOf(marker);
        assertThat(start).as("CTE %s should exist", cteName).isNotNegative();
        int end = sql.indexOf("\n)\nSELECT", start);
        assertThat(end).as("CTE %s should end before its SELECT", cteName).isGreaterThan(start);
        return sql.substring(start, end).toLowerCase(Locale.ROOT);
    }
}
