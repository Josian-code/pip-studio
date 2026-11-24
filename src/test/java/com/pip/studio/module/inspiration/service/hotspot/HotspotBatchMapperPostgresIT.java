package com.pip.studio.module.inspiration.service.hotspot;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.core.config.GlobalConfig;
import com.baomidou.mybatisplus.core.injector.DefaultSqlInjector;
import com.baomidou.mybatisplus.core.toolkit.GlobalConfigUtils;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.pip.studio.module.inspiration.entity.TbHotspotItem;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationChannelItem;
import com.pip.studio.module.inspiration.entity.TbInspirationCollectRecord;
import com.pip.studio.module.inspiration.entity.TbInspirationIndustryRelation;
import com.pip.studio.module.inspiration.entity.TbInspirationItemObservation;
import com.pip.studio.module.inspiration.entity.TbInspirationWebSubSubscription;
import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationCollectRecordMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationConfigProfileMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationIndustryMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationIndustryRelationMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationItemObservationMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationWebSubSubscriptionMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchedItem;
import com.pip.studio.module.inspiration.model.dto.HotspotChannelItemRow;
import com.pip.studio.module.inspiration.service.content.InspirationMediaCodec;
import com.pip.studio.module.inspiration.support.HotspotTestFixtures;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.pooled.PooledDataSource;
import org.apache.ibatis.io.Resources;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 使用开发 PostgreSQL 真实 schema 验证热点批量 Mapper。
 *
 * <p>测试默认不进入普通 {@code mvn test}，通过
 * {@code -Dtest=HotspotBatchMapperPostgresIT -Dhotspot.mapper.postgres=true} 显式执行。</p>
 */
class HotspotBatchMapperPostgresIT {

    private static final String[] MAPPER_RESOURCES = {
            "mapper/TbJobMapper.xml",
            "mapper/TbInspirationChannelItemMapper.xml",
            "mapper/TbHotspotItemMapper.xml",
            "mapper/TbInspirationItemObservationMapper.xml",
            "mapper/TbInspirationIndustryRelationMapper.xml",
            "mapper/TbInspirationChannelMapper.xml",
            "mapper/TbInspirationCollectRecordMapper.xml",
            "mapper/TbInspirationConfigProfileMapper.xml",
            "mapper/TbInspirationWebSubSubscriptionMapper.xml"
    };

    @Test
    void currentPolicySaveLocksReplacesAndAuditsWithoutCommittingLiveSettings() throws Exception {
        assertThat(Boolean.getBoolean("hotspot.mapper.postgres")).isTrue();
        var dataSource = new PooledDataSource("org.postgresql.Driver",
                property("hotspot.mapper.db.url", "jdbc:postgresql://localhost:15432/pip_studio"),
                property("hotspot.mapper.db.username", "pip_studio"),
                property("hotspot.mapper.db.password", "pip_studio_dev"));
        Long savedId;
        long originalCount;
        try {
            var factory = sqlSessionFactory(dataSource);
            try (var session = factory.openSession(false)) {
                var mapper = session.getMapper(TbInspirationConfigProfileMapper.class);
                var auditMapper = session.getMapper(com.pip.studio.module.audit.mapper.TbAuditLogMapper.class);
                var service = new com.pip.studio.module.inspiration.service.ops.InspirationNewsConfigService(
                        mapper, new com.pip.studio.module.audit.service.AuditLogService(auditMapper), Clock.systemUTC());
                originalCount = mapper.selectCount(null);
                var current = service.currentPublishedProfile("reading");
                var form = new com.pip.studio.module.inspiration.model.form.admin.InspirationAdminConfigSaveForm();
                form.setConfigType("reading");
                form.setExpectedProfileId(current == null ? 0L : current.getProfileId());
                form.setValues(service.effectiveConfig("reading").put("listCacheSeconds", 42));
                var saved = service.saveCurrent(form, 9L);
                savedId = saved.getProfileId();
                assertThat(service.integer("reading", "listCacheSeconds")).isEqualTo(42);
                assertThat(service.listProfiles()).hasSize(9);
                assertThat(mapper.selectCount(null)).isEqualTo(originalCount + 1);
                if (current != null) {
                    assertThat(mapper.selectById(current.getProfileId()).getStatus()).isEqualTo("archived");
                    assertThat(mapper.selectById(current.getProfileId()).getConfigJson()).isEqualTo(current.getConfigJson());
                }
                assertThat(auditMapper.selectList(new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<com.pip.studio.module.audit.entity.TbAuditLog>()
                        .eq("f_resource_type", "inspiration_config").eq("f_resource_id", savedId)))
                        .singleElement().satisfies(row -> {
                            assertThat(row.getOperatorUserId()).isEqualTo(9L);
                            assertThat(row.getSummaryJson()).contains("changes", "listCacheSeconds", "42");
                        });
                org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.saveCurrent(form, 9L))
                        .hasMessageContaining("其他管理员");
                try (var concurrent = factory.openSession(false);
                     var statement = concurrent.getConnection().prepareStatement(
                             "SELECT pg_try_advisory_xact_lock(hashtextextended('inspiration:global-policy:reading', 0))")) {
                    try (var result = statement.executeQuery()) {
                        assertThat(result.next()).isTrue();
                        assertThat(result.getBoolean(1)).isFalse();
                    }
                    concurrent.rollback();
                }
                session.rollback();
            }
            try (var session = factory.openSession(false)) {
                var mapper = session.getMapper(TbInspirationConfigProfileMapper.class);
                assertThat(mapper.selectById(savedId)).isNull();
                assertThat(mapper.selectCount(null)).isEqualTo(originalCount);
                assertThat(session.getMapper(com.pip.studio.module.audit.mapper.TbAuditLogMapper.class)
                        .selectCount(new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<com.pip.studio.module.audit.entity.TbAuditLog>()
                                .eq("f_resource_type", "inspiration_config").eq("f_resource_id", savedId))).isZero();
            }
        } finally {
            dataSource.forceCloseAll();
        }
    }

    @Test
    void detectEnableUsesRealPostgresLeaseAndStateChecksWithoutCommittingFixtures() throws Exception {
        assertThat(Boolean.getBoolean("hotspot.mapper.postgres")).isTrue();
        PooledDataSource dataSource = new PooledDataSource("org.postgresql.Driver",
                property("hotspot.mapper.db.url", "jdbc:postgresql://localhost:15432/pip_studio"),
                property("hotspot.mapper.db.username", "pip_studio"),
                property("hotspot.mapper.db.password", "pip_studio_dev"));
        long channelId = uniqueId(711), jobId = uniqueId(712), recordId = uniqueId(713);
        try {
            var factory = sqlSessionFactory(dataSource);
            try (SqlSession session = factory.openSession(false)) {
                insertExecutionFixture(session, channelId, jobId, recordId, "enable-token", LocalDateTime.now(Clock.systemUTC()));
                var channels = session.getMapper(TbInspirationChannelMapper.class);
                var records = session.getMapper(TbInspirationCollectRecordMapper.class);
                var jobs = session.getMapper(com.pip.studio.module.execution.mapper.TbJobMapper.class);
                var channel = channels.selectById(channelId);
                channel.setLifecycleStatus("disabled");
                channel.setComplianceStatus("blocked");
                channel.setManualRequired(true);
                channel.setLastCollectRecordId(recordId);
                assertThat(channels.updateById(channel)).isEqualTo(1);
                var input = com.pip.studio.common.util.JsonPayloads.objectNode();
                input.put("action", "validateAndEnableHotspotChannel");
                input.put("channel_id", channelId);
                input.put("enable_fingerprint", HotspotChannelRecoveryPolicy.enableFingerprint(channel));
                var job = jobs.selectById(jobId);
                job.setWorkspaceId(com.pip.studio.common.constant.BasicConstant.SYSTEM_WORKSPACE_ID);
                job.setUserId(9L);
                job.setInputJson(input.toString());
                job.setCancelRequested(true);
                job.setLeaseExpiresAt(Instant.now().plusSeconds(900).toString());
                assertThat(jobs.updateById(job)).isEqualTo(1);
                var run = records.selectById(recordId);
                run.setStatus("succeeded");
                run.setValidCount(1);
                run.setInvalidCount(0);
                run.setFailedCount(0);
                run.setDiagnosticJson("{\"statusCode\":200,\"partial\":false}");
                var snapshot = com.pip.studio.common.util.JsonPayloads.objectNode();
                snapshot.putObject("channel").put("executionConfigFingerprint", HotspotChannelRecoveryPolicy.configFingerprint(channel));
                run.setExecutionSnapshotJson(snapshot.toString());
                assertThat(records.updateById(run)).isEqualTo(1);
                var workspace = org.mockito.Mockito.mock(com.pip.studio.module.workspace.service.WorkspaceService.class);
                org.mockito.Mockito.when(workspace.isSystemWorkspaceOperator(job.getWorkspaceId(), 9L)).thenReturn(true);
                var jobService = new com.pip.studio.module.execution.service.JobService(jobs, null, null, workspace,
                        null, null, null, null, null);
                var audit = org.mockito.Mockito.mock(com.pip.studio.module.audit.service.AuditLogService.class);
                var cache = org.mockito.Mockito.mock(com.pip.studio.module.inspiration.service.ops.HotspotCacheService.class);
                var service = new com.pip.studio.module.inspiration.service.admin.InspirationAdminChannelManagementService(
                        channels, session.getMapper(TbHotspotItemMapper.class), null, null, null, null,
                        cache, new HotspotIdentityService(), audit, null);
                service.setExecutionServices(jobService, records);
                var context = new com.pip.studio.module.inspiration.model.dto.HotspotCollectExecutionContext(
                        jobId, "enable-token", job.getWorkspaceId(), 9L, "manual", channelId);
                org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.enableAfterValidation(context))
                        .hasMessageContaining("已取消或租约失效");
                job.setCancelRequested(false);
                job.setLeaseExpiresAt(Instant.now().minusSeconds(60).toString());
                assertThat(jobs.updateById(job)).isEqualTo(1);
                org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.enableAfterValidation(context))
                        .hasMessageContaining("已取消或租约失效");
                assertThat(channels.selectById(channelId).getLifecycleStatus()).isEqualTo("disabled");
                job.setLeaseExpiresAt(Instant.now().plusSeconds(900).toString());
                assertThat(jobs.updateById(job)).isEqualTo(1);
                service.enableAfterValidation(context);
                var enabled = channels.selectById(channelId);
                assertThat(enabled.getLifecycleStatus()).isEqualTo("active");
                assertThat(enabled.getComplianceStatus()).isEqualTo("allowed");
                assertThat(enabled.getManualRequired()).isFalse();
                assertThat(enabled.getManualRequiredTime()).isNull();
                assertThat(enabled.getRecoveryStatus()).isEqualTo("observing");
                assertThat(enabled.getSourceScope()).isEqualTo(channel.getSourceScope());
                assertThat(enabled.getCollectPolicy()).isEqualTo(channel.getCollectPolicy());
                session.rollback();
            }
            try (SqlSession session = factory.openSession(false)) {
                assertThat(session.getMapper(TbInspirationChannelMapper.class).selectById(channelId)).isNull();
            }
        } finally {
            dataSource.forceCloseAll();
        }
    }

    @Test
    void recoveryFieldsAndActiveJobProjectionRoundTripWithoutCommittingFixtures() throws Exception {
        assertThat(Boolean.getBoolean("hotspot.mapper.postgres")).isTrue();
        PooledDataSource dataSource = new PooledDataSource(
                "org.postgresql.Driver",
                property("hotspot.mapper.db.url", "jdbc:postgresql://localhost:15432/pip_studio"),
                property("hotspot.mapper.db.username", "pip_studio"),
                property("hotspot.mapper.db.password", "pip_studio_dev"));
        long channelId = uniqueId(701);
        long jobId = uniqueId(702);
        try {
            try (SqlSession session = sqlSessionFactory(dataSource).openSession(false)) {
                insertExecutionFixture(session, channelId, jobId, uniqueId(703),
                        "recovery-it-token", LocalDateTime.now(Clock.systemUTC()));
                var mapper = session.getMapper(TbInspirationChannelMapper.class);
                assertThat(mapper.lockChannelForUpdate(channelId)).isEqualTo(channelId);
                var channel = mapper.selectById(channelId);
                assertThat(channel.getRecoveryStatus()).isEqualTo("healthy");
                channel.setRecoveryStatus("pending_it");
                channel.setManualRequired(true);
                channel.setRecoveryIncidentId("recovery-mapper-it");
                channel.setRecoveryFailureCount(5);
                channel.setRecoveryRepairJobId(jobId);
                assertThat(mapper.updateById(channel)).isEqualTo(1);
                var rows = mapper.listGovernanceChannels(channelId, null,
                        "", "", "", "", "", "", "", "", "", "", "", "", "",
                        "repairing", "", 10, 0);
                assertThat(rows).singleElement().satisfies(row -> {
                    assertThat(row.getRecoveryStatus()).isEqualTo("repairing");
                    assertThat(row.getRecoveryRepairJobId()).isEqualTo(jobId);
                    assertThat(row.getRecoveryFailureCount()).isEqualTo(5);
                });
                try (var statement = session.getConnection().prepareStatement(
                        "UPDATE tb_job SET f_status = 'cancelled' WHERE f_id = ?")) {
                    statement.setLong(1, jobId);
                    statement.executeUpdate();
                }
                session.clearCache();
                assertThat(mapper.countGovernanceChannels(channelId, null,
                        "", "", "", "", "", "", "", "", "", "", "", "", "",
                        "pending_it", "")).isEqualTo(1L);
                assertThat(mapper.countGovernanceChannels(channelId, null,
                        "", "", "", "", "", "", "", "", "", "", "", "", "",
                        "repairing", "")).isZero();
                session.rollback();
            }
        } finally {
            dataSource.forceCloseAll();
        }
    }

    @Test
    void batchMappersWorkAgainstRealPostgresSchema() throws Exception {
        assertThat(Boolean.getBoolean("hotspot.mapper.postgres"))
                .as("run with -Dhotspot.mapper.postgres=true")
                .isTrue();

        PooledDataSource dataSource = new PooledDataSource(
                "org.postgresql.Driver",
                property("hotspot.mapper.db.url", "jdbc:postgresql://localhost:15432/pip_studio"),
                property("hotspot.mapper.db.username", "pip_studio"),
                property("hotspot.mapper.db.password", "pip_studio_dev")
        );
        try {
            SqlSessionFactory factory = sqlSessionFactory(dataSource);
            try (SqlSession session = factory.openSession(false)) {
                verifyChannelItemBatch(session);
                verifyHotspotBatch(session);
                verifyObservationBatch(session);
                verifyIndustryBatch(session);
                verifyPersistenceServiceChain(session);
                verifyWebSubLifecycleMapper(session);
                session.rollback();
            }
        } finally {
            dataSource.forceCloseAll();
        }
    }

    @Test
    void latestHeatObservationsReturnNewestTwoPerChannelItem() throws Exception {
        assertThat(Boolean.getBoolean("hotspot.mapper.postgres"))
                .as("run with -Dhotspot.mapper.postgres=true")
                .isTrue();

        PooledDataSource dataSource = new PooledDataSource(
                "org.postgresql.Driver",
                property("hotspot.mapper.db.url", "jdbc:postgresql://localhost:15432/pip_studio"),
                property("hotspot.mapper.db.username", "pip_studio"),
                property("hotspot.mapper.db.password", "pip_studio_dev")
        );
        try {
            SqlSessionFactory factory = sqlSessionFactory(dataSource);
            try (SqlSession session = factory.openSession(false)) {
                TbInspirationItemObservationMapper mapper =
                        session.getMapper(TbInspirationItemObservationMapper.class);
                LocalDateTime capturedBefore = LocalDateTime.of(2026, 8, 20, 7, 0);
                mapper.ensurePartition(capturedBefore.toLocalDate());
                TbInspirationItemObservation oldest = observation(
                        uniqueId(931), uniqueId(941), uniqueId(951), uniqueId(961),
                        capturedBefore.minusMinutes(3), 3
                );
                TbInspirationItemObservation middle = observation(
                        uniqueId(932), uniqueId(942), uniqueId(951), uniqueId(961),
                        capturedBefore.minusMinutes(2), 2
                );
                TbInspirationItemObservation newest = observation(
                        uniqueId(933), uniqueId(943), uniqueId(951), uniqueId(961),
                        capturedBefore.minusMinutes(1), 1
                );
                TbInspirationItemObservation otherChannelItem = observation(
                        uniqueId(934), uniqueId(944), uniqueId(952), uniqueId(962),
                        capturedBefore.minusMinutes(1), 1
                );

                assertThat(mapper.upsertBatch(
                        List.of(oldest, middle, newest, otherChannelItem)
                )).isEqualTo(4);

                List<TbInspirationItemObservation> latest = mapper.listLatestHeatObservations(
                        List.of(uniqueId(951), uniqueId(952)),
                        capturedBefore.toLocalDate().minusDays(1),
                        capturedBefore
                );
                assertThat(latest).hasSize(3);
                assertThat(latest)
                        .filteredOn(item -> item.getChannelItemId().equals(uniqueId(951)))
                        .extracting(TbInspirationItemObservation::getId)
                        .containsExactly(newest.getId(), middle.getId());
                assertThat(latest)
                        .filteredOn(item -> item.getChannelItemId().equals(uniqueId(952)))
                        .extracting(TbInspirationItemObservation::getId)
                        .containsExactly(otherChannelItem.getId());
                assertThat(latest)
                        .noneMatch(item -> item.getId().equals(oldest.getId()));
                session.rollback();
            }
        } finally {
            dataSource.forceCloseAll();
        }
    }

    @Test
    void globalHeatRecalculationSkipsConcurrentHotspotWriteAndRetriesNextWindow() throws Exception {
        assertThat(Boolean.getBoolean("hotspot.mapper.postgres"))
                .as("run with -Dhotspot.mapper.postgres=true")
                .isTrue();

        PooledDataSource dataSource = new PooledDataSource(
                "org.postgresql.Driver",
                property("hotspot.mapper.db.url", "jdbc:postgresql://localhost:15432/pip_studio"),
                property("hotspot.mapper.db.username", "pip_studio"),
                property("hotspot.mapper.db.password", "pip_studio_dev")
        );
        long hotspotId = uniqueId(901);
        LocalDateTime initialTime = LocalDateTime.of(2099, 1, 1, 0, 0);
        LocalDateTime firstCalculationTime = initialTime.plusMinutes(5);
        LocalDateTime retryCalculationTime = initialTime.plusMinutes(10);
        try {
            SqlSessionFactory factory = sqlSessionFactory(dataSource);
            try (SqlSession setup = factory.openSession(false)) {
                setup.getMapper(TbHotspotItemMapper.class).insert(
                        hotspot(hotspotId, "mapper-it-skip-locked", uniqueId(902), initialTime)
                );
                setup.commit();
            }

            try (SqlSession collector = factory.openSession(false);
                 SqlSession recalculation = factory.openSession(false)) {
                try (PreparedStatement lock = collector.getConnection().prepareStatement("""
                        SELECT f_id
                        FROM tb_hotspot_item
                        WHERE f_id = ?
                        FOR UPDATE
                        """)) {
                    lock.setLong(1, hotspotId);
                    try (ResultSet result = lock.executeQuery()) {
                        assertThat(result.next()).isTrue();
                    }
                }

                TbHotspotItemMapper mapper = recalculation.getMapper(TbHotspotItemMapper.class);
                assertThat(mapper.tryLockGlobalHeatRecalculation()).isTrue();
                assertThat(mapper.recalculateGlobalHeat(
                        initialTime.minusDays(1),
                        firstCalculationTime,
                        HotspotTrendSnapshotCalculator.HEAT_ALGORITHM_VERSION
                )).isZero();
                assertThat(hotspotHeatScoreTime(recalculation, hotspotId)).isEqualTo(initialTime);
                recalculation.rollback();
                collector.rollback();
            }

            try (SqlSession retry = factory.openSession(false)) {
                TbHotspotItemMapper mapper = retry.getMapper(TbHotspotItemMapper.class);
                assertThat(mapper.tryLockGlobalHeatRecalculation()).isTrue();
                assertThat(mapper.recalculateGlobalHeat(
                        initialTime.minusDays(1),
                        retryCalculationTime,
                        HotspotTrendSnapshotCalculator.HEAT_ALGORITHM_VERSION
                )).isEqualTo(1);
                assertThat(hotspotHeatScoreTime(retry, hotspotId)).isEqualTo(retryCalculationTime);
                retry.rollback();
            }
        } finally {
            try (SqlSession cleanup = sqlSessionFactory(dataSource).openSession(false);
                 PreparedStatement delete = cleanup.getConnection().prepareStatement(
                         "DELETE FROM tb_hotspot_item WHERE f_id = ?"
                 )) {
                delete.setLong(1, hotspotId);
                delete.executeUpdate();
                cleanup.commit();
            } finally {
                dataSource.forceCloseAll();
            }
        }
    }

    private void verifyChannelItemBatch(SqlSession session) throws Exception {
        TbInspirationChannelItemMapper mapper = session.getMapper(TbInspirationChannelItemMapper.class);
        LocalDateTime now = LocalDateTime.of(2026, 7, 15, 4, 0);
        long firstId = uniqueId(11);
        long secondId = uniqueId(12);
        TbInspirationChannelItem first = channelItem(firstId, "mapper-it-item-1", "第一条", now);
        TbInspirationChannelItem second = channelItem(secondId, "mapper-it-item-2", "第二条", now);

        TbHotspotItemMapper lockMapper = session.getMapper(TbHotspotItemMapper.class);
        assertThat(lockMapper.lockChannelItemKeys(List.of("mapper-it:1", "mapper-it:2"))).isEqualTo(2);
        List<TbInspirationChannelItem> inserted = mapper.upsertBatch(List.of(first, second));
        assertThat(inserted).extracting(TbInspirationChannelItem::getId)
                .containsExactlyInAnyOrder(firstId, secondId);
        assertThat(mapper.selectById(firstId).getTitle()).isEqualTo("第一条");

        try (PreparedStatement statement = session.getConnection().prepareStatement("""
                UPDATE tb_inspiration_channel_item
                SET f_refresh_time = 77
                WHERE f_id = ?
                """)) {
            statement.setLong(1, firstId);
            assertThat(statement.executeUpdate()).isEqualTo(1);
        }

        TbInspirationChannelItem replacement =
                channelItem(uniqueId(13), "mapper-it-item-1", "第一条已更新", now.plusMinutes(1));
        List<TbInspirationChannelItem> updated = mapper.upsertBatch(List.of(replacement));
        assertThat(updated).singleElement().extracting(TbInspirationChannelItem::getId).isEqualTo(firstId);

        try (PreparedStatement statement = session.getConnection().prepareStatement("""
                SELECT f_title, f_refresh_time, f_media_json::text, f_feed_time
                FROM tb_inspiration_channel_item
                WHERE f_id = ?
                """)) {
            statement.setLong(1, firstId);
            try (ResultSet result = statement.executeQuery()) {
                assertThat(result.next()).isTrue();
                assertThat(result.getString("f_title")).isEqualTo("第一条已更新");
                assertThat(result.getLong("f_refresh_time")).isEqualTo(77L);
                assertThat(result.getString("f_media_json")).contains("\"type\": \"image\"");
                assertThat(result.getObject("f_feed_time", LocalDateTime.class)).isEqualTo(now);
            }
        }
    }

    private void verifyHotspotBatch(SqlSession session) throws Exception {
        TbHotspotItemMapper mapper = session.getMapper(TbHotspotItemMapper.class);
        LocalDateTime now = LocalDateTime.of(2026, 7, 15, 4, 5);
        long firstId = uniqueId(21);
        long secondId = uniqueId(22);
        TbHotspotItem first = hotspot(firstId, "mapper-it-hotspot-1", uniqueId(11), now);
        TbHotspotItem second = hotspot(secondId, "mapper-it-hotspot-2", uniqueId(12), now);
        first.setHeatScore(new BigDecimal("10.0000"));
        second.setHeatScore(new BigDecimal("20.0000"));

        assertThat(mapper.lockFingerprints(List.of(first.getItemFingerprint(), second.getItemFingerprint())))
                .isEqualTo(2);
        List<TbHotspotItem> inserted = mapper.upsertBatch(List.of(first, second));
        assertThat(inserted).extracting(TbHotspotItem::getId)
                .containsExactlyInAnyOrder(firstId, secondId);
        assertThat(mapper.selectBySourceChannelItemIds(List.of(uniqueId(11))))
                .singleElement()
                .satisfies(mapped -> {
                    assertThat(mapped.getId()).isEqualTo(firstId);
                    assertThat(mapped.getHotspotKey()).isEqualTo(hex("mapper-it-hotspot-1"));
                    assertThat(mapped.getItemFingerprint()).isEqualTo(hex("mapper-it-hotspot-1"));
                    assertThat(mapped.getPrimaryChannelItemId()).isEqualTo(uniqueId(11));
                    assertThat(mapped.getSourceChannelItemIdsJson()).contains(String.valueOf(uniqueId(11)));
                    assertThat(mapped.getMergeEvidenceJson()).contains("mapper-it");
                });
        assertThat(mapper.selectLatestBySourceChannelItemId(uniqueId(11)))
                .satisfies(mapped -> {
                    assertThat(mapped).isNotNull();
                    assertThat(mapped.getId()).isEqualTo(firstId);
                    assertThat(mapped.getSourceChannelItemIdsJson()).contains(String.valueOf(uniqueId(11)));
                });

        TbHotspotItem replacement =
                hotspot(uniqueId(23), "mapper-it-hotspot-1", uniqueId(11), now.plusMinutes(1));
        replacement.setSummary("热点摘要已更新");
        replacement.setHeatScore(new BigDecimal("10.0000"));
        List<TbHotspotItem> updated = mapper.upsertBatch(List.of(replacement));
        assertThat(updated).singleElement().extracting(TbHotspotItem::getId).isEqualTo(firstId);

        try (PreparedStatement statement = session.getConnection().prepareStatement("""
                SELECT f_summary, f_source_channel_item_ids_json::text, f_heat_score_time
                FROM tb_hotspot_item
                WHERE f_id = ?
                """)) {
            statement.setLong(1, firstId);
            try (ResultSet result = statement.executeQuery()) {
                assertThat(result.next()).isTrue();
                assertThat(result.getString("f_summary")).isEqualTo("热点摘要已更新");
                assertThat(result.getString("f_source_channel_item_ids_json")).contains(String.valueOf(uniqueId(11)));
                assertThat(result.getObject("f_heat_score_time", LocalDateTime.class))
                        .isEqualTo(now.plusMinutes(1));
            }
        }

        List<TbHotspotItem> refreshed = mapper.selectBatchIds(List.of(firstId, secondId));
        assertThat(refreshed).hasSize(2);
        BigDecimal firstHeat = refreshed.stream()
                .filter(item -> item.getId().equals(firstId))
                .findFirst()
                .orElseThrow()
                .getHeatScore();
        BigDecimal secondHeat = refreshed.stream()
                .filter(item -> item.getId().equals(secondId))
                .findFirst()
                .orElseThrow()
                .getHeatScore();
        TbHotspotItem refreshedFirst = refreshed.stream()
                .filter(item -> item.getId().equals(firstId))
                .findFirst()
                .orElseThrow();
        TbHotspotItem refreshedSecond = refreshed.stream()
                .filter(item -> item.getId().equals(secondId))
                .findFirst()
                .orElseThrow();
        first.setVersion(refreshedFirst.getVersion());
        second.setVersion(refreshedSecond.getVersion());
        assertThat(firstHeat).isEqualByComparingTo(new BigDecimal("10.0000"));
        assertThat(secondHeat).isGreaterThan(firstHeat);

        first.setHeatChange(new BigDecimal("5.0000"));
        first.setTrendStatus("rising");
        second.setHeatChange(new BigDecimal("-2.0000"));
        second.setTrendStatus("falling");
        assertThat(mapper.updateTrendFacts(List.of(first, second))).isEqualTo(2);
        assertThat(mapper.selectById(firstId)).satisfies(mapped -> {
            assertThat(mapped.getHeatChange()).isEqualByComparingTo("5.0000");
            assertThat(mapped.getTrendStatus()).isEqualTo("rising");
        });
    }

    private void verifyObservationBatch(SqlSession session) throws Exception {
        TbInspirationItemObservationMapper mapper =
                session.getMapper(TbInspirationItemObservationMapper.class);
        LocalDateTime now = LocalDateTime.of(2026, 7, 15, 4, 10);
        LocalDate date = now.toLocalDate();
        mapper.ensurePartition(date);
        try (PreparedStatement statement = session.getConnection().prepareStatement(
                "SELECT to_regclass('tb_inspiration_item_observation_20260715')::text"
        ); ResultSet result = statement.executeQuery()) {
            assertThat(result.next()).isTrue();
            assertThat(result.getString(1)).isEqualTo("tb_inspiration_item_observation_20260715");
        }
        TbInspirationItemObservation first =
                observation(uniqueId(31), uniqueId(41), uniqueId(11), uniqueId(21), now, 1);
        TbInspirationItemObservation second =
                observation(uniqueId(32), uniqueId(41), uniqueId(12), uniqueId(22), now, 2);
        assertThat(mapper.upsertBatch(List.of(first, second))).isEqualTo(2);

        first.setRankNo(3);
        first.setRawHeatValue(new BigDecimal("777.0000"));
        assertThat(mapper.upsertBatch(List.of(first))).isEqualTo(1);

        assertThat(mapper.selectLatestByHotspotItemIds(
                List.of(uniqueId(21), uniqueId(22)),
                uniqueId(41)
        )).isEmpty();

        TbInspirationItemObservation previous =
                observation(
                        uniqueId(33),
                        uniqueId(42),
                        uniqueId(11),
                        uniqueId(21),
                        now.minusMinutes(5),
                        4
                );
        assertThat(mapper.upsertBatch(List.of(previous))).isEqualTo(1);
        assertThat(mapper.selectLatestByHotspotItemIds(
                List.of(uniqueId(21)),
                uniqueId(41)
        )).singleElement().satisfies(mapped -> {
            assertThat(mapped.getCollectRecordId()).isEqualTo(uniqueId(42));
            assertThat(mapped.getId()).isEqualTo(uniqueId(33));
        });
        assertThat(mapper.listTrendObservations(
                uniqueId(21),
                "",
                now.minusMinutes(10),
                10
        )).hasSize(2);

        TbInspirationItemObservation oldest = observation(
                uniqueId(34),
                uniqueId(43),
                uniqueId(11),
                uniqueId(21),
                now.minusMinutes(15),
                5
        );
        assertThat(mapper.upsertBatch(List.of(oldest))).isEqualTo(1);
        List<TbInspirationItemObservation> latestHeatObservations =
                mapper.listLatestHeatObservations(
                        List.of(uniqueId(11), uniqueId(12)),
                        date,
                        now.plusMinutes(1)
                );
        assertThat(latestHeatObservations).hasSize(3);
        assertThat(latestHeatObservations)
                .filteredOn(item -> item.getChannelItemId().equals(uniqueId(11)))
                .extracting(TbInspirationItemObservation::getId)
                .containsExactly(first.getId(), previous.getId());
        assertThat(latestHeatObservations)
                .filteredOn(item -> item.getChannelItemId().equals(uniqueId(12)))
                .extracting(TbInspirationItemObservation::getId)
                .containsExactly(second.getId());
        assertThat(latestHeatObservations)
                .noneMatch(item -> item.getId().equals(oldest.getId()));

        try (PreparedStatement statement = session.getConnection().prepareStatement("""
                SELECT count(*) AS row_count, max(f_rank_no) AS max_rank,
                       max(f_metric_json::text) AS metric_json
                FROM tb_inspiration_item_observation
                WHERE f_observation_date = ?
                  AND f_collect_record_id = ?
                """)) {
            statement.setObject(1, date);
            statement.setLong(2, uniqueId(41));
            try (ResultSet result = statement.executeQuery()) {
                assertThat(result.next()).isTrue();
                assertThat(result.getInt("row_count")).isEqualTo(2);
                assertThat(result.getInt("max_rank")).isEqualTo(3);
                assertThat(result.getString("metric_json")).contains("\"source\": \"mapper-it\"");
            }
        }
    }

    private void verifyIndustryBatch(SqlSession session) throws Exception {
        TbInspirationIndustryRelationMapper mapper =
                session.getMapper(TbInspirationIndustryRelationMapper.class);
        TbInspirationIndustryRelation first =
                industryRelation(uniqueId(51), "channel_item", uniqueId(11), uniqueId(61));
        TbInspirationIndustryRelation second =
                industryRelation(uniqueId(52), "hotspot_item", uniqueId(21), uniqueId(62));
        assertThat(mapper.upsertBatch(List.of(first, second))).isEqualTo(2);

        first.setConfidence(new BigDecimal("0.9900"));
        first.setEvidenceJson("{\"source\":\"mapper-it-updated\"}");
        assertThat(mapper.upsertBatch(List.of(first))).isEqualTo(1);
        assertThat(mapper.clearAutomaticPrimaryIndustries(
                "channel_item",
                List.of(uniqueId(11))
        )).isEqualTo(1);
        first.setPrimary(true);
        assertThat(mapper.upsertBatch(List.of(first))).isEqualTo(1);

        try (PreparedStatement statement = session.getConnection().prepareStatement("""
                SELECT f_confidence, f_evidence_json::text
                FROM tb_inspiration_industry_relation
                WHERE f_target_type = 'channel_item'
                  AND f_target_id = ?
                """)) {
            statement.setLong(1, uniqueId(11));
            try (ResultSet result = statement.executeQuery()) {
                assertThat(result.next()).isTrue();
                assertThat(result.getBigDecimal("f_confidence")).isEqualByComparingTo("0.9900");
                assertThat(result.getString("f_evidence_json")).contains("mapper-it-updated");
            }
        }
    }

    private void verifyWebSubLifecycleMapper(SqlSession session) {
        TbInspirationWebSubSubscriptionMapper mapper =
                session.getMapper(TbInspirationWebSubSubscriptionMapper.class);
        LocalDateTime now = LocalDateTime.of(2026, 7, 15, 4, 30);
        long subscriptionId = uniqueId(91);
        TbInspirationWebSubSubscription subscription = new TbInspirationWebSubSubscription();
        subscription.setId(subscriptionId);
        subscription.setChannelId(uniqueId(92));
        subscription.setHubUrl("https://hub.example.com/");
        subscription.setHubUrlHash(hex("websub-hub"));
        subscription.setTopicUrl("https://source.example.com/feed");
        subscription.setTopicUrlHash(hex("websub-topic"));
        subscription.setCallbackKey("0123456789abcdef0123456789abcdef");
        subscription.setSecretRef(
                "derived-hmac-sha256:v1:0123456789abcdef0123456789abcdef"
        );
        subscription.setStatus("discovered");
        subscription.setVerificationStatus("unverified");
        subscription.setLeaseSeconds(0);
        subscription.setNextActionTime(now.minusMinutes(1));
        subscription.setFailureCount(0);
        subscription.setLastErrorCode("none");
        subscription.setLastErrorMessage("");
        subscription.setDiagnosticJson("{}");

        assertThat(mapper.insert(subscription)).isEqualTo(1);
        assertThat(mapper.claimDueSubscriptionIds(now, now.plusMinutes(1), 10))
                .containsExactly(subscriptionId);
        assertThat(mapper.markIneligibleSubscriptionsDue(now.plusMinutes(2), 10))
                .isEqualTo(1);
        assertThat(mapper.confirmUnsubscribe(
                subscriptionId,
                subscription.getTopicUrl(),
                now.plusMinutes(3),
                "{\"action\":\"verification\",\"mode\":\"unsubscribe\"}"
        )).isEqualTo(1);
        assertThat(mapper.selectById(subscriptionId).getStatus()).isEqualTo("unsubscribed");
    }

    private void verifyPersistenceServiceChain(SqlSession session) throws Exception {
        TbHotspotItemMapper hotspotMapper = session.getMapper(TbHotspotItemMapper.class);
        TbInspirationChannelMapper channelMapper = session.getMapper(TbInspirationChannelMapper.class);
        TbInspirationChannelItemMapper channelItemMapper =
                session.getMapper(TbInspirationChannelItemMapper.class);
        TbInspirationCollectRecordMapper collectRecordMapper =
                session.getMapper(TbInspirationCollectRecordMapper.class);
        TbInspirationItemObservationMapper observationMapper =
                session.getMapper(TbInspirationItemObservationMapper.class);
        TbInspirationIndustryRelationMapper itemIndustryMapper =
                session.getMapper(TbInspirationIndustryRelationMapper.class);
        TbInspirationIndustryMapper industryMapper =
                session.getMapper(TbInspirationIndustryMapper.class);
        TbInspirationConfigProfileMapper configProfileMapper =
                session.getMapper(TbInspirationConfigProfileMapper.class);

        long channelId = uniqueId(101);
        long jobId = uniqueId(102);
        long recordId = uniqueId(103);
        String executionToken = "mapper-it-execution-token";
        LocalDateTime startedTime = LocalDateTime.of(2026, 7, 15, 4, 30);
        insertExecutionFixture(
                session,
                channelId,
                jobId,
                recordId,
                executionToken,
                startedTime
        );

        TbInspirationChannel channel = channelMapper.selectById(channelId);
        TbInspirationCollectRecord run = collectRecordMapper.selectById(recordId);
        assertThat(channel).isNotNull();
        assertThat(run).isNotNull();
        assertThat(collectRecordMapper.lockCollectExecution(recordId, jobId, executionToken))
                .isEqualTo(recordId);

        Clock clock = Clock.fixed(Instant.parse("2026-07-15T04:30:00Z"), ZoneOffset.UTC);
        HotspotPersistenceService service = new HotspotPersistenceService(
                hotspotMapper,
                session.getMapper(TbInspirationPlatformMapper.class),
                channelMapper,
                channelItemMapper,
                collectRecordMapper,
                observationMapper,
                industryMapper,
                itemIndustryMapper,
                configProfileMapper,
                new HotspotIdentityService(),
                new HotspotTextClassifier(),
                new HotspotTrendSnapshotCalculator(),
                new InspirationMediaCodec(),
                new PersistenceExecutionSnapshotFactory(
                        configProfileMapper,
                        session.getMapper(TbInspirationPlatformMapper.class),
                        new HotspotIdentityService()
                ),
                null,
                new HotspotAdaptiveRefreshPolicy(clock),
                new HotspotDiscoveryEventPublisher(event -> {
                }),
                clock
        );
        List<HotspotFetchedItem> items = List.of(
                fetchedHotlistItem(
                        "OpenAI 发布热点采集模型",
                        "https://example.com/mapper-it/hotspot-1",
                        "mapper-it-hotspot-1",
                        1,
                        1200D
                ),
                fetchedHotlistItem(
                        "AI 智能体进入热榜",
                        "https://example.com/mapper-it/hotspot-2",
                        "mapper-it-hotspot-2",
                        2,
                        900D
                )
        );

        HotspotPersistenceService.PersistResult first =
                service.persistFetchedItems(channel, run, items, true);
        HotspotPersistenceService.PersistResult replay =
                service.persistFetchedItems(channel, run, items, true);

        assertThat(first.insertedCount()).isEqualTo(2);
        assertThat(first.normalizedCount()).isEqualTo(2);
        assertThat(first.observationCount()).isEqualTo(2);
        assertThat(replay.insertedCount()).isZero();
        assertThat(replay.unchangedCount()).isEqualTo(2);
        assertThat(replay.observationCount()).isEqualTo(2);

        assertThat(count(
                session,
                "SELECT count(*) FROM tb_inspiration_channel_item WHERE f_channel_id = ?",
                channelId
        )).isEqualTo(2L);
        assertThat(count(
                session,
                """
                        SELECT count(*)
                        FROM tb_hotspot_item hotspot
                        WHERE EXISTS (
                            SELECT 1
                            FROM jsonb_array_elements_text(hotspot.f_source_channel_item_ids_json) source_id
                            JOIN tb_inspiration_channel_item channel_item
                              ON channel_item.f_id = source_id::bigint
                            WHERE channel_item.f_channel_id = ?
                        )
                        """,
                channelId
        )).isEqualTo(2L);
        assertThat(count(
                session,
                """
                        SELECT count(*)
                        FROM tb_inspiration_item_observation
                        WHERE f_collect_record_id = ?
                        """,
                recordId
        )).isEqualTo(2L);
        assertThat(count(
                session,
                """
                        SELECT count(*)
                        FROM tb_inspiration_industry_relation relation
                        WHERE relation.f_target_id IN (
                            SELECT f_id
                            FROM tb_inspiration_channel_item
                            WHERE f_channel_id = ?
                            UNION ALL
                            SELECT hotspot.f_id
                            FROM tb_hotspot_item hotspot
                            WHERE EXISTS (
                                SELECT 1
                                FROM jsonb_array_elements_text(
                                    hotspot.f_source_channel_item_ids_json
                                ) source_id
                                JOIN tb_inspiration_channel_item channel_item
                                  ON channel_item.f_id = source_id::bigint
                                WHERE channel_item.f_channel_id = ?
                            )
                        )
                        """,
                channelId,
                channelId
        )).isEqualTo(4L);

        service.markRunSuccess(run, replay, true);
        TbInspirationCollectRecord completed = collectRecordMapper.selectById(recordId);
        TbInspirationChannel completedChannel = channelMapper.selectById(channelId);
        assertThat(completed.getStatus()).isEqualTo("succeeded");
        assertThat(completed.getInsertedCount()).isZero();
        assertThat(completed.getUnchangedCount()).isEqualTo(2);
        assertThat(completedChannel.getLastCollectRecordId()).isEqualTo(recordId);
        assertThat(completedChannel.getLastSnapshotCollectRecordId()).isEqualTo(recordId);

        long standaloneChannelItemId = uniqueId(104);
        TbInspirationChannelItem standaloneChannelItem = channelItem(
                standaloneChannelItemId,
                "mapper-it-channel-fact-only",
                "未关联批次观测的渠道热点",
                startedTime.minusHours(1)
        );
        standaloneChannelItem.setChannelId(channelId);
        standaloneChannelItem.setCurrentRankNo(0);
        standaloneChannelItem.setHeatScore(new BigDecimal("15.0000"));
        standaloneChannelItem.setPresenceStatus("off_board");
        assertThat(channelItemMapper.insert(standaloneChannelItem)).isEqualTo(1);

        LocalDateTime retentionCutoff = startedTime.minusDays(7);
        try (PreparedStatement statement = session.getConnection().prepareStatement("""
                UPDATE tb_inspiration_channel_item
                SET f_summary = 'OpenAI 发布热点采集模型'
                WHERE f_channel_id = ?
                  AND f_title = 'AI 智能体进入热榜'
                """)) {
            statement.setLong(1, channelId);
            assertThat(statement.executeUpdate()).isEqualTo(1);
        }
        try (PreparedStatement statement = session.getConnection().prepareStatement("""
                UPDATE tb_hotspot_item hotspot
                SET f_summary = 'OpenAI 发布热点采集模型'
                FROM tb_inspiration_channel_item channel_item
                WHERE hotspot.f_primary_channel_item_id = channel_item.f_id
                  AND channel_item.f_channel_id = ?
                  AND channel_item.f_title = 'AI 智能体进入热榜'
                """)) {
            statement.setLong(1, channelId);
            assertThat(statement.executeUpdate()).isEqualTo(1);
        }
        List<TbHotspotItem> globalSearchRows = hotspotMapper.listGlobalSearchHotspots(
                "OpenAI 发布热点采集模型",
                "",
                null,
                null,
                retentionCutoff,
                30,
                0
        );
        assertThat(globalSearchRows).hasSizeGreaterThanOrEqualTo(2);
        assertThat(globalSearchRows.getFirst().getTitle()).isEqualTo("OpenAI 发布热点采集模型");

        assertThat(hotspotMapper.countChannelHotspots(
                null,
                channelId,
                "",
                "",
                "",
                "",
                null,
                null,
                retentionCutoff,
                false,
                null,
                null
        )).isEqualTo(3L);
        List<HotspotChannelItemRow> channelRows = hotspotMapper.listChannelHotspots(
                null,
                channelId,
                "",
                "",
                "",
                "",
                null,
                null,
                retentionCutoff,
                false,
                null,
                null,
                30,
                0
        );
        assertThat(channelRows).hasSize(3);
        assertThat(channelRows.getFirst().getHeatScore())
                .isGreaterThan(channelRows.getLast().getHeatScore());
        assertThat(channelRows.getLast().getChannelItemId()).isEqualTo(standaloneChannelItemId);
        assertThat(channelRows.getLast().getHotspotItemId()).isNull();

        List<HotspotChannelItemRow> channelSearchRows = hotspotMapper.listChannelHotspots(
                null,
                channelId,
                "",
                "",
                "OpenAI 发布热点采集模型",
                "",
                null,
                null,
                retentionCutoff,
                false,
                null,
                null,
                30,
                0
        );
        assertThat(channelSearchRows).hasSizeGreaterThanOrEqualTo(2);
        Long exactTitleChannelItemId = channelItemMapper.selectList(
                        new LambdaQueryWrapper<TbInspirationChannelItem>()
                                .eq(TbInspirationChannelItem::getChannelId, channelId)
                                .eq(TbInspirationChannelItem::getTitle, "OpenAI 发布热点采集模型")
                ).stream()
                .map(TbInspirationChannelItem::getId)
                .findFirst()
                .orElseThrow();
        assertThat(channelSearchRows.getFirst().getChannelItemId()).isEqualTo(exactTitleChannelItemId);

        try (PreparedStatement statement = session.getConnection().prepareStatement("""
                UPDATE tb_inspiration_channel_item
                SET f_current_rank_no = CASE
                        WHEN f_title = 'OpenAI 发布热点采集模型' THEN 2026
                        ELSE 2027
                    END,
                    f_meta_json = jsonb_set(
                        jsonb_set(
                            f_meta_json,
                            '{heatEvidence,sourceTopN}',
                            to_jsonb(1818000000),
                            true
                        ),
                        '{heatEvidence,heatVersion}',
                        to_jsonb('legacy'::text),
                        true
                    )
                WHERE f_channel_id = ?
                  AND f_title IN ('OpenAI 发布热点采集模型', 'AI 智能体进入热榜')
                """)) {
            statement.setLong(1, channelId);
            assertThat(statement.executeUpdate()).isEqualTo(2);
        }
        try (PreparedStatement statement = session.getConnection().prepareStatement("""
                UPDATE tb_inspiration_item_observation observation
                SET f_rank_no = CASE
                        WHEN channel_item.f_title = 'OpenAI 发布热点采集模型' THEN 2026
                        ELSE 2027
                    END
                FROM tb_inspiration_channel_item channel_item
                WHERE observation.f_collect_record_id = ?
                  AND observation.f_channel_item_id = channel_item.f_id
                  AND channel_item.f_channel_id = ?
                  AND channel_item.f_title IN (
                      'OpenAI 发布热点采集模型',
                      'AI 智能体进入热榜'
                  )
                """)) {
            statement.setLong(1, recordId);
            statement.setLong(2, channelId);
            assertThat(statement.executeUpdate()).isEqualTo(2);
        }

        assertThat(hotspotMapper.tryLockGlobalHeatRecalculation()).isTrue();
        int recalculated = hotspotMapper.recalculateGlobalHeat(
                startedTime.minusDays(7),
                startedTime.plusMinutes(2),
                HotspotTrendSnapshotCalculator.HEAT_ALGORITHM_VERSION
        );
        assertThat(recalculated).isPositive();
        try (PreparedStatement statement = session.getConnection().prepareStatement("""
                SELECT h.f_merge_evidence_json::text
                FROM tb_hotspot_item h
                WHERE EXISTS (
                    SELECT 1
                    FROM jsonb_array_elements_text(h.f_source_channel_item_ids_json) source_id
                    JOIN tb_inspiration_channel_item ci
                      ON ci.f_id = source_id::bigint
                    WHERE ci.f_channel_id = ?
                )
                ORDER BY h.f_id
                LIMIT 1
                """)) {
            statement.setLong(1, channelId);
            try (ResultSet result = statement.executeQuery()) {
                assertThat(result.next()).isTrue();
                assertThat(result.getString(1))
                        .contains("\"heatVersion\": \"heat-v9\"")
                        .contains("\"platformContributions\": [");
            }
        }
        try (PreparedStatement statement = session.getConnection().prepareStatement("""
                SELECT
                    MAX(hotspot.f_heat_score)
                        FILTER (WHERE channel_item.f_title = 'OpenAI 发布热点采集模型')
                        AS first_score,
                    MAX(hotspot.f_heat_score)
                        FILTER (WHERE channel_item.f_title = 'AI 智能体进入热榜')
                        AS second_score,
                    MAX(
                        hotspot.f_merge_evidence_json
                            #>> '{platformContributions,0,rankNo}'
                    ) FILTER (WHERE channel_item.f_title = 'OpenAI 发布热点采集模型')
                        AS first_rank,
                    MAX(
                        hotspot.f_merge_evidence_json
                            #>> '{platformContributions,0,rankNo}'
                    ) FILTER (WHERE channel_item.f_title = 'AI 智能体进入热榜')
                        AS second_rank
                FROM tb_hotspot_item hotspot
                JOIN LATERAL jsonb_array_elements_text(
                    hotspot.f_source_channel_item_ids_json
                ) source_id ON true
                JOIN tb_inspiration_channel_item channel_item
                  ON channel_item.f_id = source_id::bigint
                WHERE channel_item.f_channel_id = ?
                  AND channel_item.f_title IN (
                      'OpenAI 发布热点采集模型',
                      'AI 智能体进入热榜'
                  )
                """)) {
            statement.setLong(1, channelId);
            try (ResultSet result = statement.executeQuery()) {
                assertThat(result.next()).isTrue();
                assertThat(result.getBigDecimal("first_score"))
                        .isGreaterThan(result.getBigDecimal("second_score"));
                assertThat(result.getBigDecimal("first_score"))
                        .isLessThan(new BigDecimal("100"));
                assertThat(result.getString("first_rank")).isEqualTo("1");
                assertThat(result.getString("second_rank")).isEqualTo("2");
            }
        }
    }

    private void insertExecutionFixture(
            SqlSession session,
            long channelId,
            long jobId,
            long recordId,
            String executionToken,
            LocalDateTime startedTime
    ) throws Exception {
        try (PreparedStatement platform = session.getConnection().prepareStatement("""
                INSERT INTO tb_inspiration_platform (
                    f_id,
                    f_platform_key,
                    f_platform_name
                ) VALUES (?, ?, 'Mapper IT 平台')
                """)) {
            platform.setLong(1, uniqueId(100));
            platform.setString(2, "mapper-it-platform-" + channelId);
            assertThat(platform.executeUpdate()).isEqualTo(1);
        }
        try (PreparedStatement channel = session.getConnection().prepareStatement("""
                INSERT INTO tb_inspiration_channel (
                    f_id,
                    f_source_scope,
                    f_platform_id,
                    f_channel_key,
                    f_channel_name,
                    f_source_kind,
                    f_hotlist_enabled,
                    f_subscription_enabled,
                    f_entry_type,
                    f_collect_policy,
                    f_collect_mode,
                    f_adapter_code,
                    f_config_status,
                    f_config_hash,
                    f_lifecycle_status,
                    f_compliance_status
                ) VALUES (?, 'system', ?, ?, 'Mapper IT 热榜', 'json', true, false,
                          'executable_channel', 'always', 'json', 'mapper-it',
                          'ready', ?, 'active', 'allowed')
                """)) {
            channel.setLong(1, channelId);
            channel.setLong(2, uniqueId(100));
            channel.setString(3, "mapper-it-hotlist-" + channelId);
            channel.setString(4, hex("mapper-it-config"));
            assertThat(channel.executeUpdate()).isEqualTo(1);
        }
        try (PreparedStatement job = session.getConnection().prepareStatement("""
                INSERT INTO tb_job (
                    f_id,
                    f_workspace_id,
                    f_type,
                    f_status,
                    f_input_json,
                    f_output_json,
                    f_execution_token
                ) VALUES (?, 0, 'hotspot_global_refresh', 'running', '{}', '{}', ?)
                """)) {
            job.setLong(1, jobId);
            job.setString(2, executionToken);
            assertThat(job.executeUpdate()).isEqualTo(1);
        }
        try (PreparedStatement record = session.getConnection().prepareStatement("""
                INSERT INTO tb_inspiration_collect_record (
                    f_id,
                    f_channel_id,
                    f_job_id,
                    f_execution_token,
                    f_collect_mode,
                    f_adapter_code,
                    f_channel_config_schema_version,
                    f_channel_config_hash,
                    f_started_time
                ) VALUES (?, ?, ?, ?, 'json', 'mapper-it',
                          'inspiration-channel-v1', ?, ?)
                """)) {
            record.setLong(1, recordId);
            record.setLong(2, channelId);
            record.setLong(3, jobId);
            record.setString(4, executionToken);
            record.setString(5, hex("mapper-it-config"));
            record.setObject(6, startedTime);
            assertThat(record.executeUpdate()).isEqualTo(1);
        }
    }

    private HotspotFetchedItem fetchedHotlistItem(
            String title,
            String url,
            String externalId,
            int rank,
            double heat
    ) {
        return HotspotTestFixtures.sourceItem(
                title,
                "Mapper IT 热榜",
                url,
                "https://example.com/mapper-it/cover.png",
                heat,
                "AI 热点集成测试摘要",
                "2026-07-15T04:25:00Z",
                false,
                externalId,
                rank,
                BigDecimal.valueOf(heat).toPlainString(),
                "{\"source\":\"mapper-it\"}",
                "mapper-it",
                "",
                hex(externalId + "-payload")
        );
    }

    private long count(SqlSession session, String sql, long... values) throws Exception {
        try (PreparedStatement statement = session.getConnection().prepareStatement(sql)) {
            for (int index = 0; index < values.length; index++) {
                statement.setLong(index + 1, values[index]);
            }
            try (ResultSet result = statement.executeQuery()) {
                assertThat(result.next()).isTrue();
                return result.getLong(1);
            }
        }
    }

    private SqlSessionFactory sqlSessionFactory(PooledDataSource dataSource) throws Exception {
        MybatisConfiguration configuration = new MybatisConfiguration(new Environment(
                "hotspot-mapper-postgres",
                new JdbcTransactionFactory(),
                dataSource
        ));
        GlobalConfig.DbConfig dbConfig = new GlobalConfig.DbConfig()
                .setIdType(IdType.ASSIGN_ID)
                .setLogicDeleteField("deleted")
                .setLogicDeleteValue("1")
                .setLogicNotDeleteValue("0");
        GlobalConfigUtils.setGlobalConfig(
                configuration,
                new GlobalConfig()
                        .setDbConfig(dbConfig)
                        .setSqlInjector(new DefaultSqlInjector())
        );
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        interceptor.addInnerInterceptor(new OptimisticLockerInnerInterceptor());
        configuration.addInterceptor(interceptor);
        configuration.addMapper(TbInspirationChannelItemMapper.class);
        configuration.addMapper(com.pip.studio.module.execution.mapper.TbJobMapper.class);
        configuration.addMapper(TbHotspotItemMapper.class);
        configuration.addMapper(TbInspirationItemObservationMapper.class);
        configuration.addMapper(TbInspirationIndustryRelationMapper.class);
        configuration.addMapper(TbInspirationChannelMapper.class);
        configuration.addMapper(TbInspirationCollectRecordMapper.class);
        configuration.addMapper(TbInspirationIndustryMapper.class);
        configuration.addMapper(TbInspirationConfigProfileMapper.class);
        configuration.addMapper(com.pip.studio.module.audit.mapper.TbAuditLogMapper.class);
        configuration.addMapper(TbInspirationPlatformMapper.class);
        configuration.addMapper(TbInspirationWebSubSubscriptionMapper.class);
        for (String mapperResource : MAPPER_RESOURCES) {
            try (InputStream input = Resources.getResourceAsStream(mapperResource)) {
                new XMLMapperBuilder(
                        input,
                        configuration,
                        mapperResource,
                        configuration.getSqlFragments()
                ).parse();
            }
        }
        return new MybatisSqlSessionFactoryBuilder().build(configuration);
    }

    private TbInspirationChannelItem channelItem(
            long id,
            String key,
            String title,
            LocalDateTime time
    ) {
        TbInspirationChannelItem item = new TbInspirationChannelItem();
        item.setId(id);
        item.setChannelId(uniqueId(1));
        item.setChannelItemKey(key);
        item.setExternalId(key);
        item.setTitleFingerprint(hex(key + "-title"));
        item.setContentFingerprint(hex(key + "-" + title));
        item.setTitle(title);
        item.setSummary("批量 Mapper 集成测试");
        item.setContentFormat("html");
        item.setContentBody("<p>" + title + "</p>");
        item.setContentSizeBytes((long) item.getContentBody().length());
        item.setAuthor("mapper-it");
        item.setContentLanguage("zh-CN");
        item.setSourceUrl("https://example.com/" + key);
        item.setCanonicalUrl("https://example.com/" + key);
        item.setCanonicalUrlHash(hex(key + "-url"));
        item.setCoverSourceUrl("https://example.com/" + key + ".png");
        item.setMediaSchemaVersion("inspiration-media-v2");
        item.setMediaJson("{\"schemaVersion\":2,\"items\":[{\"mediaKey\":\"m_mapper_image\",\"type\":\"image\",\"sourceUrl\":\"https://example.com/image.png\"}]}");
        item.setPublishedTime(time);
        item.setPublishedTimeReliable(true);
        item.setFeedTime(time);
        item.setCurrentRankNo(1);
        item.setHeatAvailable(true);
        item.setCurrentRawHeatText("100");
        item.setCurrentRawHeatValue(new BigDecimal("100.0000"));
        item.setHeatScore(new BigDecimal("90.0000"));
        item.setMetricJson("{\"source\":\"mapper-it\"}");
        item.setComplianceStatus("review");
        item.setComplianceReason("none");
        item.setRightsStatus("unknown");
        item.setLicenseCode("unknown");
        item.setAttributionText("");
        item.setFirstSeenTime(time);
        item.setLastSeenTime(time);
        item.setContentChangedTime(time);
        item.setPresenceStatus("active");
        item.setExpireTime(time.plusDays(7));
        item.setMetaJson("{\"source\":\"mapper-it\"}");
        return item;
    }

    private TbHotspotItem hotspot(long id, String key, long channelItemId, LocalDateTime time) {
        TbHotspotItem item = new TbHotspotItem();
        item.setId(id);
        item.setHotspotKey(hex(key));
        item.setItemFingerprint(hex(key));
        item.setTitleFingerprint(hex(key + "-title"));
        item.setTitle(key);
        item.setSummary("热点摘要");
        item.setPrimaryChannelItemId(channelItemId);
        item.setSourceChannelItemIdsJson("[" + channelItemId + "]");
        item.setHeatScore(new BigDecimal("88.0000"));
        item.setHeatChange(BigDecimal.ZERO);
        item.setHeatScoreTime(time);
        item.setChannelCoverageCount(1);
        item.setPlatformCoverageCount(1);
        item.setTrendStatus("new");
        item.setFirstSeenTime(time);
        item.setLastSeenTime(time);
        item.setDisplayStatus("active");
        item.setSuppressionReason("none");
        item.setMergeEvidenceJson("{\"source\":\"mapper-it\"}");
        return item;
    }

    private LocalDateTime hotspotHeatScoreTime(SqlSession session, long hotspotId) throws Exception {
        try (PreparedStatement statement = session.getConnection().prepareStatement("""
                SELECT f_heat_score_time
                FROM tb_hotspot_item
                WHERE f_id = ?
                """)) {
            statement.setLong(1, hotspotId);
            try (ResultSet result = statement.executeQuery()) {
                assertThat(result.next()).isTrue();
                return result.getTimestamp(1).toLocalDateTime();
            }
        }
    }

    private TbInspirationItemObservation observation(
            long id,
            long collectRecordId,
            long channelItemId,
            long hotspotItemId,
            LocalDateTime time,
            int rank
    ) {
        TbInspirationItemObservation item = new TbInspirationItemObservation();
        item.setObservationDate(time.toLocalDate());
        item.setId(id);
        item.setCollectRecordId(collectRecordId);
        item.setChannelItemId(channelItemId);
        item.setHotspotItemId(hotspotItemId);
        item.setCapturedTime(time);
        item.setHitInRecord(true);
        item.setRankNo(rank);
        item.setHeatSource("observed");
        item.setRawHeatText("500");
        item.setRawHeatValue(new BigDecimal("500.0000"));
        item.setHeatScore(new BigDecimal("80.0000"));
        item.setChannelCoverageCount(1);
        item.setPlatformCoverageCount(1);
        item.setTrendStatus("new");
        item.setObservationStatus("observed");
        item.setObservationReason("present_in_collect_record");
        item.setMissCount(0);
        item.setHeatConfidence(new BigDecimal("0.9000"));
        item.setHeatReason("source_metric");
        item.setMetricJson("{\"source\":\"mapper-it\"}");
        item.setTrackingTier("active");
        item.setCreateTime(time);
        return item;
    }

    private TbInspirationIndustryRelation industryRelation(
            long id,
            String targetType,
            long targetId,
            long industryId
    ) {
        TbInspirationIndustryRelation item = new TbInspirationIndustryRelation();
        item.setId(id);
        item.setTargetType(targetType);
        item.setTargetId(targetId);
        item.setTargetFingerprint(hex(targetType + "-" + targetId));
        item.setIndustryId(industryId);
        item.setPrimary(true);
        item.setMatchType("keyword");
        item.setConfidence(new BigDecimal("0.8800"));
        item.setEvidenceJson("{\"source\":\"mapper-it\"}");
        item.setClassifierVersion("mapper-it-v1");
        item.setCorrectionReason("none");
        return item;
    }

    private long uniqueId(int suffix) {
        return 8_880_000_000_000_000L + suffix;
    }

    private String hex(String value) {
        return String.format("%064x", Math.abs((long) value.hashCode()));
    }

    private String property(String name, String defaultValue) {
        return System.getProperty(name, defaultValue);
    }
}
