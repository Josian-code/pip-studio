package com.pip.studio.module.inspiration.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.constant.BasicConstant;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchedItem;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchResult;
import com.pip.studio.module.external.hotspot.model.dto.HotspotSourceAuthorDTO;
import com.pip.studio.module.external.hotspot.model.dto.HotspotSourceMediaDTO;
import com.pip.studio.module.inspiration.entity.TbHotspotItem;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationChannelItem;
import com.pip.studio.module.inspiration.entity.TbInspirationCollectRecord;
import com.pip.studio.module.inspiration.entity.TbInspirationConfigProfile;
import com.pip.studio.module.inspiration.entity.TbInspirationIndustry;
import com.pip.studio.module.inspiration.entity.TbInspirationIndustryRelation;
import com.pip.studio.module.inspiration.entity.TbInspirationItemObservation;
import com.pip.studio.module.inspiration.entity.TbInspirationPlatform;
import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationCollectRecordMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationConfigProfileMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationIndustryMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationIndustryRelationMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationItemObservationMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotCollectExecutionContext;
import com.pip.studio.module.inspiration.model.dto.HotspotDiscoveredDTO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotAdaptiveRefreshPolicy;
import com.pip.studio.module.inspiration.service.hotspot.HotspotDiscoveryEventPublisher;
import com.pip.studio.module.inspiration.service.hotspot.HotspotPersistenceService;
import com.pip.studio.module.inspiration.service.hotspot.HotspotTextClassifier;
import com.pip.studio.module.inspiration.service.hotspot.PersistenceExecutionSnapshotFactory;
import com.pip.studio.module.inspiration.service.content.InspirationMediaCodec;
import com.pip.studio.module.inspiration.service.hotspot.HotspotIdentityService;
import com.pip.studio.module.inspiration.service.hotspot.HotspotTrendSnapshotCalculator;
import com.pip.studio.module.inspiration.support.HotspotTestFixtures;
import com.pip.studio.module.material.service.ObjectStorageService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HotspotPersistenceServiceTest {

    @Mock
    private TbHotspotItemMapper hotspotItemMapper;
    @Mock
    private TbInspirationPlatformMapper platformMapper;
    @Mock
    private TbInspirationChannelMapper channelMapper;
    @Mock
    private TbInspirationChannelItemMapper channelItemMapper;
    @Mock
    private TbInspirationCollectRecordMapper collectRecordMapper;
    @Mock
    private TbInspirationItemObservationMapper observationMapper;
    @Mock
    private ObjectStorageService objectStorageService;
    @Mock
    private HotspotDiscoveryEventPublisher discoveryEventPublisher;

    @BeforeEach
    void initMyBatisMetadata() {
        lenient().when(channelItemMapper.updateRuntimeBatch(any())).thenAnswer(invocation ->
                new ArrayList<>((Collection<TbInspirationChannelItem>) invocation.getArgument(0)));
        lenient().when(hotspotItemMapper.updateRuntimeBatch(any())).thenAnswer(invocation ->
                new ArrayList<>((Collection<TbHotspotItem>) invocation.getArgument(0)));
        initTableInfo(TbHotspotItem.class);
        initTableInfo(TbInspirationChannel.class);
        initTableInfo(TbInspirationChannelItem.class);
        initTableInfo(TbInspirationCollectRecord.class);
        initTableInfo(TbInspirationItemObservation.class);
        lenient().when(collectRecordMapper.lockJobExecution(anyLong(), anyString()))
                .thenAnswer(invocation -> invocation.getArgument(0));
        lenient().when(collectRecordMapper.lockCollectExecution(anyLong(), anyLong(), anyString()))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void startRunUsesJobIdAsTheIdempotentExecutionIdentity() {
        when(collectRecordMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(null);

        TbInspirationCollectRecord record = service().startRun(
                subscriptionChannel(),
                new HotspotCollectExecutionContext(9001L, 11L, 100L, "first_follow")
        );

        assertThat(record.getJobId()).isEqualTo(9001L);
        assertThat(record.getExecutionToken()).isEqualTo("legacy:9001");
        assertThat(record.getChannelId()).isEqualTo(71L);
        assertThat(record.getTriggerType()).isEqualTo("first_follow");
        assertThat(record.getStatus()).isEqualTo("running");
        assertThat(record.getFetchedCount()).isZero();
        assertThat(record.getValidCount()).isZero();
        assertThat(record.getSkippedCount()).isZero();
        verify(collectRecordMapper).insert(record);
    }

    @Test
    void startRunSnapshotsPlatformIdentityAndHeatWeight() {
        TbInspirationPlatform platform = new TbInspirationPlatform();
        platform.setId(1001L);
        platform.setPlatformKey("openai");
        platform.setPlatformName("OpenAI");
        platform.setHeatWeight(BigDecimal.ONE);
        when(platformMapper.selectById(1001L)).thenReturn(platform);
        when(collectRecordMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(null);

        TbInspirationCollectRecord record = service().startRun(
                subscriptionChannel(),
                new HotspotCollectExecutionContext(9003L, 11L, 100L, "manual")
        );

        JsonNode platformSnapshot = JsonPayloads.parseJson(record.getExecutionSnapshotJson()).path("platform");
        assertThat(platformSnapshot.path("platformId").asLong()).isEqualTo(1001L);
        assertThat(platformSnapshot.path("platformKey").asText()).isEqualTo("openai");
        assertThat(platformSnapshot.path("platformName").asText()).isEqualTo("OpenAI");
        assertThat(platformSnapshot.path("heatWeight").decimalValue()).isEqualByComparingTo("1.0000");
        verify(platformMapper).selectById(1001L);
    }

    @Test
    void reclaimedJobAdoptsNewExecutionTokenAndResetsExistingRecord() {
        TbInspirationCollectRecord existing = runningRecord(8002L, 71L);
        existing.setJobId(9002L);
        existing.setExecutionToken("old-token");
        existing.setStatus("failed");
        existing.setFetchedCount(30);
        existing.setFinishedTime(LocalDateTime.now());
        when(collectRecordMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(existing);
        when(collectRecordMapper.lockJobExecution(9002L, "new-token")).thenReturn(9002L);

        TbInspirationCollectRecord record = service().startRun(
                subscriptionChannel(),
                new HotspotCollectExecutionContext(9002L, "new-token", 11L, 100L, "retry")
        );

        assertThat(record).isSameAs(existing);
        assertThat(record.getExecutionToken()).isEqualTo("new-token");
        assertThat(record.getStatus()).isEqualTo("running");
        assertThat(record.getFetchedCount()).isZero();
        assertThat(record.getFinishedTime()).isNull();
        verify(collectRecordMapper).updateById(record);
        verify(collectRecordMapper, never()).insert(any(TbInspirationCollectRecord.class));
    }

    @Test
    void contentExpiryUsesTheFrozenBatchPolicy() {
        AtomicReference<TbInspirationChannelItem> insertedItem = captureChannelItemBatch();
        var record = runningRecord(8101L, 71L);
        record.setStartedTime(LocalDateTime.of(2026, 7, 12, 12, 0));
        record.setExecutionSnapshotJson("{\"profiles\":{\"retention\":{\"config\":{\"channelItemDays\":2}}}}");
        when(collectRecordMapper.selectById(8101L)).thenReturn(record);
        service().persistFetchedItems(subscriptionChannel(), 8101L, List.of(fetchedItem()));
        assertThat(insertedItem.get().getExpireTime()).isEqualTo(record.getStartedTime().plusDays(2));
    }

    @Test
    void rankFallbackIsNeverPersistedAsAnObservedRawMetric() {
        var captured = captureChannelItemBatch();
        when(collectRecordMapper.selectById(8101L)).thenReturn(runningRecord(8101L, 72L));
        var row = HotspotTestFixtures.sourceItem(
                "只有排名的新闻", "格隆汇事件", "https://example.com/news/1", "",
                75D, "新闻摘要", "2026-09-06T00:00:00Z", false, "1", 9,
                "", "{}", "", "", "rank-only");
        assertThat(row.rawHeatValue()).isZero();
        assertThat(row.hot()).isPositive();
        service().persistFetchedItems(hotlistChannel(), 8101L, List.of(row));
        assertThat(captured.get().getCurrentRawHeatText()).isEqualTo("unavailable");
        assertThat(captured.get().getCurrentRawHeatValue()).isZero();
    }

    @ParameterizedTest
    @CsvSource({"false,0,false,false", "true,100,false,false", "true,80,false,true", "true,80,true,false"})
    void industryConfigurationControlsActualClassificationWithoutOverwritingManualLabels(
            boolean enabled, int threshold, boolean manual, boolean writes) {
        var capturedItem = captureChannelItemBatch();
        var industryMapper = org.mockito.Mockito.mock(com.pip.studio.module.inspiration.mapper.TbInspirationIndustryMapper.class);
        var relationMapper = org.mockito.Mockito.mock(com.pip.studio.module.inspiration.mapper.TbInspirationIndustryRelationMapper.class);
        var profiles = org.mockito.Mockito.mock(com.pip.studio.module.inspiration.mapper.TbInspirationConfigProfileMapper.class);
        var classifier = org.mockito.Mockito.mock(com.pip.studio.module.inspiration.service.hotspot.HotspotTextClassifier.class);
        var service = service();
        org.springframework.test.util.ReflectionTestUtils.setField(service, "industryMapper", industryMapper);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "itemIndustryMapper", relationMapper);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "configProfileMapper", profiles);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "textClassifier", classifier);
        initTableInfo(com.pip.studio.module.inspiration.entity.TbInspirationIndustry.class);
        initTableInfo(com.pip.studio.module.inspiration.entity.TbInspirationIndustryRelation.class);
        var record = runningRecord(8101L, 71L);
        record.setExecutionSnapshotJson("""
                {"profiles":{"industry":{"config":{"autoClassificationEnabled":%s,"minimumAutoConfidencePercent":%s}}}}
                """.formatted(enabled, threshold));
        when(collectRecordMapper.selectById(8101L)).thenReturn(record);
        if (enabled) {
            var industry = new com.pip.studio.module.inspiration.entity.TbInspirationIndustry();
            industry.setId(1L);
            industry.setIndustryKey("tech");
            industry.setIndustryName("科技");
            industry.setClassificationScope("content");
            industry.setLifecycleStatus("active");
            industry.setKeywordJson("[\"openai\"]");
            when(industryMapper.selectList(any())).thenReturn(List.of(industry));
            when(classifier.compile(any())).thenReturn(
                    new com.pip.studio.module.inspiration.service.hotspot.HotspotTextClassifier().compile(List.of(industry)));
            when(relationMapper.selectList(any())).thenAnswer(invocation -> {
                if (!manual) return List.of();
                var relation = new com.pip.studio.module.inspiration.entity.TbInspirationIndustryRelation();
                relation.setTargetType("channel_item");
                relation.setTargetId(capturedItem.get().getId());
                relation.setPrimary(true);
                relation.setMatchType("manual");
                return List.of(relation);
            });
        }
        service.persistFetchedItems(subscriptionChannel(), 8101L, List.of(fetchedItem()));
        assertThat(capturedItem.get()).isNotNull();
        if (writes) verify(relationMapper).upsertBatch(any());
        else verify(relationMapper, never()).upsertBatch(any());
        if (!enabled) org.mockito.Mockito.verifyNoInteractions(industryMapper, relationMapper, classifier);
        org.mockito.Mockito.verifyNoInteractions(profiles);
    }

    @ParameterizedTest
    @CsvSource({
            "unchanged,false", "confidence_scale,false", "evidence_format,false",
            "dictionary,true", "profile,true", "fingerprint,true", "confidence,true",
            "evidence,true", "not_primary,true", "multiple_primary,true"
    })
    void repeatedCollectionOnlyRewritesChangedAutomaticClassification(String change, boolean rewrites) {
        var capturedItem = captureChannelItemBatch();
        when(channelItemMapper.selectList(any())).thenAnswer(invocation ->
                capturedItem.get() == null ? List.of() : List.of(capturedItem.get()));
        var industryMapper = org.mockito.Mockito.mock(TbInspirationIndustryMapper.class);
        var relationMapper = org.mockito.Mockito.mock(TbInspirationIndustryRelationMapper.class);
        var profiles = org.mockito.Mockito.mock(TbInspirationConfigProfileMapper.class);
        var classifier = org.mockito.Mockito.spy(new HotspotTextClassifier());
        var service = service();
        org.springframework.test.util.ReflectionTestUtils.setField(service, "industryMapper", industryMapper);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "itemIndustryMapper", relationMapper);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "configProfileMapper", profiles);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "textClassifier", classifier);
        initTableInfo(TbInspirationIndustry.class);
        initTableInfo(TbInspirationIndustryRelation.class);

        var profile = new TbInspirationConfigProfile();
        profile.setId(77L);
        when(profiles.selectById(77L)).thenReturn(profile);
        var record = runningRecord(8101L, 71L);
        record.setExecutionSnapshotJson("""
                {"profiles":{"industry":{"id":77,"config":{
                  "autoClassificationEnabled":true,"minimumAutoConfidencePercent":80}}}}
                """);
        when(collectRecordMapper.selectById(8101L)).thenReturn(record);
        var industry = new TbInspirationIndustry();
        industry.setId(1L);
        industry.setIndustryKey("tech");
        industry.setIndustryName("科技");
        industry.setClassificationScope("content");
        industry.setLifecycleStatus("active");
        industry.setKeywordJson("[\"openai\"]");
        when(industryMapper.selectList(any())).thenReturn(List.of(industry));
        List<TbInspirationIndustryRelation> savedRelations = new ArrayList<>();
        when(relationMapper.selectList(any())).thenAnswer(invocation -> new ArrayList<>(savedRelations));
        when(relationMapper.clearAutomaticPrimaryIndustries(eq("channel_item"), any())).thenAnswer(invocation -> {
            savedRelations.forEach(relation -> relation.setPrimary(false));
            return savedRelations.size();
        });
        when(relationMapper.upsertBatch(any())).thenAnswer(invocation -> {
            Collection<TbInspirationIndustryRelation> written = invocation.getArgument(0);
            for (var relation : written) {
                savedRelations.removeIf(existing -> existing.getIndustryId().equals(relation.getIndustryId()));
                savedRelations.add(relation);
            }
            return written.size();
        });

        service.persistFetchedItems(subscriptionChannel(), 8101L, List.of(fetchedItem()));
        assertThat(savedRelations).hasSize(1);
        var existing = savedRelations.getFirst();
        String previousClassifierVersion = existing.getClassifierVersion();
        String expectedFingerprint = existing.getTargetFingerprint();
        String expectedEvidence = existing.getEvidenceJson();
        switch (change) {
            case "confidence_scale" -> existing.setConfidence(existing.getConfidence().setScale(8));
            case "evidence_format" -> existing.setEvidenceJson("""
                    { "matchedKeywords": ["openai"], "evidence": "keyword:tech" }
                    """);
            case "dictionary" -> industry.setKeywordJson("[\"openai\",\"unused-keyword\"]");
            case "profile" -> existing.setIndustryProfileId(76L);
            case "fingerprint" -> existing.setTargetFingerprint("previous-content");
            case "confidence" -> existing.setConfidence(new BigDecimal("0.81"));
            case "evidence" -> existing.setEvidenceJson("{\"evidence\":\"old\"}");
            case "not_primary" -> existing.setPrimary(false);
            case "multiple_primary" -> {
                var other = new TbInspirationIndustryRelation();
                other.setId(999L);
                other.setTargetType(existing.getTargetType());
                other.setTargetId(existing.getTargetId());
                other.setIndustryId(2L);
                other.setPrimary(true);
                other.setMatchType("keyword");
                savedRelations.add(other);
            }
            default -> { }
        }

        service.persistFetchedItems(subscriptionChannel(), 8101L, List.of(fetchedItem()));

        verify(classifier, times(2)).compile(any());
        verify(relationMapper, times(rewrites ? 2 : 1)).clearAutomaticPrimaryIndustries(eq("channel_item"), any());
        verify(relationMapper, times(rewrites ? 2 : 1)).upsertBatch(any());
        assertThat(existing.getPrimary()).isTrue();
        assertThat(existing.getConfidence()).isEqualByComparingTo("0.82");
        assertThat(existing.getIndustryProfileId()).isEqualTo(77L);
        assertThat(existing.getTargetFingerprint()).isEqualTo(expectedFingerprint);
        assertThat(JsonPayloads.parseJson(existing.getEvidenceJson())).isEqualTo(JsonPayloads.parseJson(expectedEvidence));
        if ("dictionary".equals(change)) {
            assertThat(existing.getClassifierVersion()).isNotEqualTo(previousClassifierVersion);
        }
        assertThat(savedRelations.stream().filter(relation -> Boolean.TRUE.equals(relation.getPrimary())))
                .containsExactly(existing);
    }

    @Test
    void subscriptionPersistsOneChannelFactAndObservationWithoutNormalizedHotspot() {
        AtomicReference<TbInspirationChannelItem> insertedItem = captureChannelItemBatch();

        HotspotPersistenceService.PersistResult result = service().persistFetchedItems(
                subscriptionChannel(),
                8101L,
                List.of(fetchedItem())
        );

        assertThat(result.insertedCount()).isEqualTo(1);
        assertThat(result.normalizedCount()).isZero();
        assertThat(result.observationCount()).isEqualTo(1);
        assertThat(insertedItem.get().getChannelId()).isEqualTo(71L);
        assertThat(insertedItem.get().getCurrentRankNo()).isZero();
        assertThat(insertedItem.get().getHeatAvailable()).isFalse();
        verify(hotspotItemMapper, never()).insertIgnoreDuplicateHotspotKey(any());

        ArgumentCaptor<Collection<TbInspirationItemObservation>> observationCaptor = collectionCaptor();
        verify(observationMapper).upsertBatch(observationCaptor.capture());
        assertThat(observationCaptor.getValue()).hasSize(1);
        TbInspirationItemObservation observation = observationCaptor.getValue().iterator().next();
        assertThat(observation.getCollectRecordId()).isEqualTo(8101L);
        assertThat(observation.getHotspotItemId()).isNull();
        assertThat(observation.getRankNo()).isNull();
        assertThat(observation.getHeatRankNo()).isZero();
        assertThat(observation.getHeatScore()).isNull();
    }

    @Test
    void subscriptionPersistsEveryFetchedItemWithoutAnInMemoryItemCap() {
        when(channelItemMapper.upsertBatch(any())).thenAnswer(invocation ->
                new ArrayList<>((Collection<TbInspirationChannelItem>) invocation.getArgument(0)));
        List<HotspotFetchedItem> rows = new ArrayList<>();
        for (int index = 1; index <= 105; index++) {
            rows.add(fetchedItem(index));
        }

        HotspotPersistenceService.PersistResult result = service().persistFetchedItems(
                subscriptionChannel(),
                8102L,
                rows
        );

        assertThat(result.fetchedCount()).isEqualTo(105);
        assertThat(result.validCount()).isEqualTo(105);
        assertThat(result.insertedCount()).isEqualTo(105);
        assertThat(result.observationCount()).isEqualTo(105);
        ArgumentCaptor<Collection<TbInspirationChannelItem>> itemCaptor = collectionCaptor();
        verify(channelItemMapper).upsertBatch(itemCaptor.capture());
        assertThat(itemCaptor.getValue()).hasSize(105);
    }

    @Test
    void largeFeedUsesBoundedSqlBatchesWithoutDroppingItemsOrObservations() {
        captureChannelItemBatch();
        var rows = java.util.stream.IntStream.rangeClosed(1, 1500).mapToObj(this::fetchedItem).toList();

        var result = service().persistFetchedItems(subscriptionChannel(), 8102L, rows);

        assertThat(result.fetchedCount()).isEqualTo(1500);
        assertThat(result.validCount()).isEqualTo(1500);
        assertThat(result.insertedCount()).isEqualTo(1500);
        assertThat(result.observationCount()).isEqualTo(1500);
        ArgumentCaptor<Collection<TbInspirationChannelItem>> items = collectionCaptor();
        verify(channelItemMapper, times(8)).upsertBatch(items.capture());
        assertThat(items.getAllValues()).allSatisfy(batch -> assertThat(batch.size()).isBetween(1, 200));
        assertThat(items.getAllValues().stream().flatMap(Collection::stream)
                .map(TbInspirationChannelItem::getChannelItemKey).distinct().count()).isEqualTo(1500);
        ArgumentCaptor<Collection<TbInspirationItemObservation>> observations = collectionCaptor();
        verify(observationMapper, times(8)).upsertBatch(observations.capture());
        assertThat(observations.getAllValues()).allSatisfy(batch -> assertThat(batch.size()).isBetween(1, 200));
        assertThat(observations.getAllValues().stream().mapToInt(Collection::size).sum()).isEqualTo(1500);
    }

    @Test
    void hotlistBatchPrefetchesIdentitiesAndObservationsOnce() {
        TbInspirationPlatform platform = new TbInspirationPlatform();
        platform.setId(1002L);
        platform.setHeatWeight(BigDecimal.ONE);
        when(platformMapper.selectById(1002L)).thenReturn(platform);
        when(channelItemMapper.upsertBatch(any())).thenAnswer(invocation ->
                new ArrayList<>((Collection<TbInspirationChannelItem>) invocation.getArgument(0)));
        when(hotspotItemMapper.upsertBatch(any())).thenAnswer(invocation ->
                new ArrayList<>((Collection<TbHotspotItem>) invocation.getArgument(0)));
        HotspotFetchedItem first = HotspotTestFixtures.sourceItem(
                "第一条热榜",
                "微博热搜",
                "https://example.com/hot/1",
                "",
                1000D,
                "第一条摘要",
                "2026-07-11T12:00:00Z",
                false,
                "hot-1",
                1,
                "1000",
                "{\"hot\":1000}",
                "author-1",
                "",
                "digest-1"
        );
        HotspotFetchedItem second = HotspotTestFixtures.sourceItem(
                "第二条热榜",
                "微博热搜",
                "https://example.com/hot/2",
                "",
                800D,
                "第二条摘要",
                "2026-07-11T12:01:00Z",
                false,
                "hot-2",
                2,
                "800",
                "{\"hot\":800}",
                "author-2",
                "",
                "digest-2"
        );

        HotspotPersistenceService.PersistResult result = service().persistFetchedItems(
                hotlistChannel(),
                8107L,
                List.of(first, second),
                false
        );

        assertThat(result.insertedCount()).isEqualTo(2);
        assertThat(result.normalizedCount()).isEqualTo(2);
        assertThat(result.observationCount()).isEqualTo(2);
        verify(channelItemMapper, times(1)).selectList(any(LambdaQueryWrapper.class));
        verify(hotspotItemMapper, times(1)).selectBySourceChannelItemIds(any());
        verify(hotspotItemMapper, times(1)).selectList(any(LambdaQueryWrapper.class));
        verify(hotspotItemMapper, times(1)).lockChannelItemKeys(any());
        verify(hotspotItemMapper, times(1)).lockFingerprints(any());
        verify(observationMapper, times(1)).selectList(any(LambdaQueryWrapper.class));
        verify(observationMapper, times(1)).selectLatestByChannelItemIds(any());
        verify(observationMapper, times(1)).ensurePartition(any());
        verify(channelItemMapper, times(1)).upsertBatch(any());
        verify(platformMapper, times(1)).selectById(1002L);
        ArgumentCaptor<Collection<TbInspirationChannelItem>> channelItemCaptor = collectionCaptor();
        verify(channelItemMapper).upsertBatch(channelItemCaptor.capture());
        assertThat(channelItemCaptor.getValue())
                .allSatisfy(item -> assertThat(item.getMetaJson())
                        .doesNotContain("heatVersion")
                        .contains("\"platformWeight\":1.0000"));
        ArgumentCaptor<Collection<TbHotspotItem>> hotspotCaptor = collectionCaptor();
        verify(hotspotItemMapper, times(1)).upsertBatch(hotspotCaptor.capture());
        assertThat(hotspotCaptor.getValue())
                .hasSize(2)
                .allSatisfy(item -> {
                    assertThat(item.getHeatScoreTime()).isNotNull();
                    assertThat(item.getMergeEvidenceJson())
                            .contains("\"platformContributions\":[")
                            .doesNotContain("\"platformContributions\":{}");
                });
        InOrder hotspotWriteOrder = inOrder(hotspotItemMapper);
        hotspotWriteOrder.verify(hotspotItemMapper).lockChannelItemKeys(any());
        hotspotWriteOrder.verify(hotspotItemMapper).lockFingerprints(any());
        hotspotWriteOrder.verify(hotspotItemMapper).upsertBatch(any());
        verify(observationMapper, times(1)).upsertBatch(any());

        ArgumentCaptor<List<HotspotDiscoveredDTO>> eventCaptor = listCaptor();
        verify(discoveryEventPublisher).publishAfterCommit(eventCaptor.capture());
        assertThat(eventCaptor.getValue())
                .hasSize(2)
                .allSatisfy(event -> {
                    assertThat(event.platformId()).isEqualTo(1002L);
                    assertThat(event.channelId()).isEqualTo(72L);
                    assertThat(event.hotspotId()).isNotNull();
                    assertThat(event.observationId()).isNotNull();
                    assertThat(event.changeType()).isEqualTo("created");
                    assertThat(event.provenance()).contains("\"adapterCode\":\"generic_rss\"");
                });
    }

    @Test
    void offBoardWriteUsesVersionReturnedByHitWriteForSameHotspot() {
        var hit = existingHotlistItem();
        var missing = existingHotlistItem();
        missing.setId(hit.getId() + 1);
        String fingerprint = new HotspotIdentityService().itemFingerprint(hit.getCanonicalUrl(), hit.getTitle());
        var assigned = existingHotspot(hit);
        assigned.setHotspotKey(fingerprint);
        assigned.setItemFingerprint(fingerprint);
        assigned.setSourceChannelItemIdsJson("[" + hit.getId() + "," + missing.getId() + "]");
        assigned.setVersion(29L);
        var fingerprintMatch = new TbHotspotItem();
        org.springframework.beans.BeanUtils.copyProperties(assigned, fingerprintMatch);
        var previous = new TbInspirationItemObservation();
        previous.setChannelItemId(missing.getId());
        when(channelItemMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(List.of(hit), List.of(missing));
        when(channelItemMapper.upsertBatch(any())).thenAnswer(invocation ->
                List.copyOf((Collection<TbInspirationChannelItem>) invocation.getArgument(0)));
        when(hotspotItemMapper.selectBySourceChannelItemIds(any())).thenReturn(List.of(assigned));
        when(hotspotItemMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(fingerprintMatch));
        when(observationMapper.selectLatestByChannelItemIds(any())).thenReturn(List.of(previous));
        var expectedVersion = new java.util.concurrent.atomic.AtomicLong(29);
        org.mockito.stubbing.Answer<List<TbHotspotItem>> write = invocation -> {
            Collection<TbHotspotItem> items = invocation.getArgument(0);
            assertThat(items).singleElement().satisfies(item -> {
                assertThat(item.getId()).isEqualTo(assigned.getId());
                assertThat(item.getVersion()).isEqualTo(expectedVersion.get());
            });
            var returned = new TbHotspotItem();
            org.springframework.beans.BeanUtils.copyProperties(items.iterator().next(), returned);
            returned.setVersion(expectedVersion.incrementAndGet());
            return List.of(returned);
        };
        lenient().doAnswer(write).when(hotspotItemMapper).upsertBatch(any());
        lenient().doAnswer(write).when(hotspotItemMapper).updateRuntimeBatch(any());

        var result = service().persistFetchedItems(hotlistChannel(), 8112L, List.of(fetchedItem()), true);

        assertThat(expectedVersion.get()).isEqualTo(31L);
        assertThat(result.observationCount()).isEqualTo(2);
        ArgumentCaptor<Collection<TbInspirationItemObservation>> observations = collectionCaptor();
        verify(observationMapper).upsertBatch(observations.capture());
        assertThat(observations.getValue()).anySatisfy(row -> {
            assertThat(row.getChannelItemId()).isEqualTo(missing.getId());
            assertThat(row.getHitInRecord()).isFalse();
        });
    }

    @Test
    void repeatedCollectionConsolidatesExistingUrlsAndKeepsTheStrongerSource() {
        var current = existingHotlistItem();
        var other = existingHotlistItem();
        other.setId(9202L);
        other.setChannelId(73L);
        other.setLastSeenTime(LocalDateTime.now(Clock.systemUTC()).minusMinutes(1));
        var otherChannel = hotlistChannel();
        otherChannel.setId(73L);
        otherChannel.setPlatformId(1003L);
        var canonical = existingHotspot(other);
        canonical.setId(9300L);
        canonical.setFirstSeenTime(other.getLastSeenTime());
        var duplicate = existingHotspot(current);
        String urlFingerprint = new HotspotIdentityService().itemFingerprint(current.getCanonicalUrl(), current.getTitle());
        duplicate.setHotspotKey(urlFingerprint);
        duplicate.setItemFingerprint(urlFingerprint);
        duplicate.setFirstSeenTime(other.getLastSeenTime());

        when(channelItemMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(List.of(current), List.of(), List.of(current), List.of());
        captureChannelItemBatch();
        when(channelItemMapper.selectBatchIds(any())).thenReturn(List.of(other));
        when(channelMapper.selectBatchIds(any())).thenReturn(List.of(otherChannel));
        when(hotspotItemMapper.selectBySourceChannelItemIds(any())).thenReturn(List.of(duplicate), List.of(canonical));
        when(hotspotItemMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(List.of(duplicate), List.of(canonical, duplicate), List.of(duplicate), List.of(canonical));
        when(hotspotItemMapper.upsertBatch(any())).thenAnswer(invocation ->
                List.copyOf((Collection<TbHotspotItem>) invocation.getArgument(0)));

        for (long runId : List.of(8111L, 8112L)) {
            service().persistFetchedItems(hotlistChannel(), runId, List.of(fetchedItem()), true);
            assertThat(duplicate.getDisplayStatus()).isEqualTo("suppressed");
            assertThat(duplicate.getSourceChannelItemIdsJson()).isEqualTo("[]");
            assertThat(canonical.getPlatformCoverageCount()).isEqualTo(2);
            assertThat(JsonPayloads.parseJson(canonical.getSourceChannelItemIdsJson())).hasSize(2);
            assertThat(canonical.getPrimaryChannelItemId()).isEqualTo(other.getId());
        }
    }

    @Test
    void hotlistMovesChannelFactToExistingFingerprintHotspot() {
        TbInspirationChannelItem existingChannelItem = existingHotlistItem();
        TbHotspotItem previouslyAssigned = existingHotspot(existingChannelItem);
        previouslyAssigned.setItemFingerprint("a".repeat(64));
        previouslyAssigned.setHotspotKey("a".repeat(64));
        previouslyAssigned.setFirstSeenTime(existingChannelItem.getFirstSeenTime());
        previouslyAssigned.setLastSeenTime(existingChannelItem.getLastSeenTime());

        String targetFingerprint = new HotspotIdentityService().itemFingerprint(
                existingChannelItem.getCanonicalUrl(),
                existingChannelItem.getTitle()
        );
        TbHotspotItem fingerprintTarget = existingHotspot(existingChannelItem);
        fingerprintTarget.setId(9302L);
        fingerprintTarget.setItemFingerprint(targetFingerprint);
        fingerprintTarget.setHotspotKey(targetFingerprint);
        fingerprintTarget.setSourceChannelItemIdsJson("[]");
        fingerprintTarget.setFirstSeenTime(existingChannelItem.getFirstSeenTime());
        fingerprintTarget.setLastSeenTime(existingChannelItem.getLastSeenTime());

        when(platformMapper.selectById(1002L)).thenReturn(new TbInspirationPlatform());
        when(channelItemMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(List.of(existingChannelItem));
        when(channelItemMapper.upsertBatch(any())).thenAnswer(invocation ->
                new ArrayList<>((Collection<TbInspirationChannelItem>) invocation.getArgument(0)));
        when(hotspotItemMapper.selectBySourceChannelItemIds(any()))
                .thenReturn(List.of(previouslyAssigned));
        when(hotspotItemMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(List.of(fingerprintTarget));
        when(hotspotItemMapper.upsertBatch(any())).thenAnswer(invocation ->
                new ArrayList<>((Collection<TbHotspotItem>) invocation.getArgument(0)));

        HotspotPersistenceService.PersistResult result = service().persistFetchedItems(
                hotlistChannel(),
                8111L,
                List.of(fetchedItem()),
                true
        );

        assertThat(result.normalizedCount()).isEqualTo(1);
        ArgumentCaptor<Collection<TbHotspotItem>> hotspotCaptor = collectionCaptor();
        verify(hotspotItemMapper).upsertBatch(hotspotCaptor.capture());
        verify(hotspotItemMapper).updateRuntimeBatch(hotspotCaptor.capture());
        List<TbHotspotItem> persistedHotspots = hotspotCaptor.getAllValues().stream()
                .flatMap(Collection::stream)
                .toList();
        assertThat(persistedHotspots)
                .anySatisfy(item -> {
                    assertThat(item.getId()).isEqualTo(previouslyAssigned.getId());
                    assertThat(item.getSourceChannelItemIdsJson()).isEqualTo("[]");
                    assertThat(item.getDisplayStatus()).isEqualTo("suppressed");
                    assertThat(item.getSuppressionReason()).isEqualTo("fingerprint_reassigned");
                })
                .anySatisfy(item -> {
                    assertThat(item.getId()).isEqualTo(fingerprintTarget.getId());
                    assertThat(item.getItemFingerprint()).isEqualTo(targetFingerprint);
                    assertThat(item.getSourceChannelItemIdsJson())
                            .contains(String.valueOf(existingChannelItem.getId()));
                    assertThat(item.getDisplayStatus()).isEqualTo("active");
                });

        ArgumentCaptor<Collection<TbInspirationItemObservation>> observationCaptor = collectionCaptor();
        verify(observationMapper).upsertBatch(observationCaptor.capture());
        assertThat(observationCaptor.getValue())
                .singleElement()
                .satisfies(observation ->
                        assertThat(observation.getHotspotItemId()).isEqualTo(fingerprintTarget.getId()));
    }

    @Test
    void hotlistPersistenceFallsBackToReturnedPositionForCorruptedRanks() {
        TbInspirationPlatform platform = new TbInspirationPlatform();
        platform.setId(1002L);
        platform.setHeatWeight(BigDecimal.ONE);
        when(platformMapper.selectById(1002L)).thenReturn(platform);
        when(channelItemMapper.upsertBatch(any())).thenAnswer(invocation ->
                new ArrayList<>((Collection<TbInspirationChannelItem>) invocation.getArgument(0)));
        when(hotspotItemMapper.upsertBatch(any())).thenAnswer(invocation ->
                new ArrayList<>((Collection<TbHotspotItem>) invocation.getArgument(0)));
        HotspotFetchedItem first = HotspotTestFixtures.sourceItem(
                "错误年份排名第一条",
                "测试热榜",
                "https://example.com/hot/corrupted-1",
                "",
                1000D,
                "第一条摘要",
                "2026-07-11T12:00:00Z",
                false,
                "corrupted-1",
                2026,
                "1000",
                "{\"hot\":1000}",
                "author-1",
                "",
                "corrupted-digest-1"
        );
        HotspotFetchedItem second = HotspotTestFixtures.sourceItem(
                "错误时间戳排名第二条",
                "测试热榜",
                "https://example.com/hot/corrupted-2",
                "",
                900D,
                "第二条摘要",
                "2026-07-11T12:01:00Z",
                false,
                "corrupted-2",
                1818000000,
                "900",
                "{\"hot\":900}",
                "author-2",
                "",
                "corrupted-digest-2"
        );

        service().persistFetchedItems(
                hotlistChannel(),
                8110L,
                List.of(first, second),
                true
        );

        ArgumentCaptor<Collection<TbInspirationChannelItem>> captor = collectionCaptor();
        verify(channelItemMapper).upsertBatch(captor.capture());
        List<TbInspirationChannelItem> persisted = new ArrayList<>(captor.getValue());
        assertThat(persisted).extracting(TbInspirationChannelItem::getCurrentRankNo)
                .containsExactly(1, 2);
        assertThat(persisted.getFirst().getHeatScore())
                .isGreaterThan(persisted.getLast().getHeatScore());
        assertThat(persisted)
                .allSatisfy(item -> assertThat(item.getMetaJson())
                        .contains("\"sourceTopN\":30")
                        .doesNotContain("heatVersion"));
    }

    @Test
    void hotlistObservationPersistsTheSingleUnifiedHeatAndItsDelta() {
        AtomicReference<TbHotspotItem> persistedHotspot = new AtomicReference<>();
        when(channelItemMapper.upsertBatch(any())).thenAnswer(invocation ->
                new ArrayList<>((Collection<TbInspirationChannelItem>) invocation.getArgument(0)));
        when(hotspotItemMapper.upsertBatch(any())).thenAnswer(invocation -> {
            List<TbHotspotItem> items =
                    new ArrayList<>((Collection<TbHotspotItem>) invocation.getArgument(0));
            persistedHotspot.set(items.getFirst());
            return items;
        });
        when(observationMapper.selectLatestByHotspotItemIds(any(), any())).thenAnswer(invocation -> {
            TbInspirationItemObservation previous = new TbInspirationItemObservation();
            previous.setHotspotItemId(persistedHotspot.get().getId());
            previous.setHeatScore(new BigDecimal("40.0000"));
            previous.setMetricJson("{}");
            previous.setCapturedTime(LocalDateTime.of(2026, 7, 16, 11, 55));
            return List.of(previous);
        });

        HotspotPersistenceService.PersistResult result = service().persistFetchedItems(
                hotlistChannel(),
                8108L,
                List.of(HotspotTestFixtures.sourceItem(
                        "全网热度测试",
                        "微博热搜",
                        "https://example.com/hot/global-heat",
                        "",
                        1000D,
                        "测试摘要",
                        "2026-07-16T11:59:00Z",
                        false,
                        "global-heat",
                        1,
                        "1000",
                        "{\"hot\":1000}",
                        "author",
                        "",
                        "digest-global-heat"
                )),
                true
        );

        assertThat(result.observationCount()).isEqualTo(1);
        ArgumentCaptor<Collection<TbInspirationItemObservation>> observationCaptor = collectionCaptor();
        verify(observationMapper).upsertBatch(observationCaptor.capture());
        TbInspirationItemObservation observation = observationCaptor.getValue().iterator().next();
        assertThat(observation.getHeatScore())
                .isEqualByComparingTo(persistedHotspot.get().getHeatScore())
                .isBetween(BigDecimal.ZERO, new BigDecimal("100.0000"));
        assertThat(observation.getHeatRankNo()).isZero();

        ArgumentCaptor<Collection<TbHotspotItem>> trendCaptor = collectionCaptor();
        verify(hotspotItemMapper).updateTrendFacts(trendCaptor.capture());
        TbHotspotItem trendFact = trendCaptor.getValue().iterator().next();
        assertThat(trendFact.getHeatChange()).isEqualByComparingTo(
                observation.getHeatScore().subtract(new BigDecimal("40.0000"))
        );
        assertThat(trendFact.getTrendStatus()).isEqualTo("burst");
        verify(observationMapper).selectLatestByHotspotItemIds(any(), eq(8108L));
    }

    @Test
    void replayingUnchangedSubscriptionItemDoesNotWriteDuplicateObservation() {
        LocalDateTime startedTime = LocalDateTime.of(2026, 7, 11, 23, 59, 59);
        TbInspirationCollectRecord collectRecord = new TbInspirationCollectRecord();
        collectRecord.setId(8106L);
        collectRecord.setStartedTime(startedTime);
        when(collectRecordMapper.selectById(8106L)).thenReturn(collectRecord);

        AtomicReference<TbInspirationChannelItem> channelItem = new AtomicReference<>();
        when(channelItemMapper.selectList(any(LambdaQueryWrapper.class))).thenAnswer(invocation ->
                channelItem.get() == null ? List.of() : List.of(channelItem.get()));
        when(channelItemMapper.upsertBatch(any())).thenAnswer(invocation -> {
            List<TbInspirationChannelItem> items =
                    new ArrayList<>((Collection<TbInspirationChannelItem>) invocation.getArgument(0));
            if (!items.isEmpty()) {
                channelItem.set(items.getFirst());
            }
            return items;
        });

        HotspotPersistenceService service = service();
        HotspotPersistenceService.PersistResult first =
                service.persistFetchedItems(subscriptionChannel(), 8106L, List.of(fetchedItem()));
        HotspotPersistenceService.PersistResult replay =
                service.persistFetchedItems(subscriptionChannel(), 8106L, List.of(fetchedItem()));

        ArgumentCaptor<Collection<TbInspirationItemObservation>> inserted = collectionCaptor();
        verify(observationMapper).upsertBatch(inserted.capture());
        assertThat(inserted.getValue()).hasSize(1);
        TbInspirationItemObservation observation = inserted.getValue().iterator().next();
        assertThat(first.observationCount()).isEqualTo(1);
        assertThat(replay.observationCount()).isZero();
        verify(channelItemMapper, times(1)).upsertBatch(any());
        verify(channelItemMapper, times(1)).updateRuntimeBatch(any());
        assertThat(observation.getCapturedTime()).isEqualTo(startedTime);
        assertThat(observation.getObservationDate()).isEqualTo(startedTime.toLocalDate());

        ArgumentCaptor<List<HotspotDiscoveredDTO>> eventCaptor = listCaptor();
        verify(discoveryEventPublisher, times(2)).publishAfterCommit(eventCaptor.capture());
        HotspotDiscoveredDTO firstEvent = eventCaptor.getAllValues().get(0).getFirst();
        HotspotDiscoveredDTO replayEvent = eventCaptor.getAllValues().get(1).getFirst();
        assertThat(firstEvent.discoveryId()).isEqualTo(replayEvent.discoveryId());
        assertThat(firstEvent.changeType()).isEqualTo("created");
        assertThat(firstEvent.contentChanged()).isTrue();
        assertThat(firstEvent.observationId()).isNotNull();
        assertThat(firstEvent.hotspotId()).isNull();
        assertThat(firstEvent.contentAvailability()).isEqualTo("feed-summary");
        assertThat(replayEvent.changeType()).isEqualTo("updated");
        assertThat(replayEvent.contentChanged()).isFalse();
        assertThat(replayEvent.observationId()).isNull();
    }

    @Test
    void subscriptionPersistsSanitizedContentAndSourceUpdatedTime() {
        AtomicReference<TbInspirationChannelItem> insertedItem = captureChannelItemBatch();

        HotspotFetchedItem item = withContent(
                fetchedItem(),
                "html",
                "<p>完整 RSS 正文</p>",
                "2026-07-11T13:00:00Z"
        );
        service().persistFetchedItems(subscriptionChannel(), 8103L, List.of(item));

        TbInspirationChannelItem persisted = insertedItem.get();
        assertThat(persisted.getContentFormat()).isEqualTo("html");
        assertThat(persisted.getContentBody()).isEqualTo("<p>完整 RSS 正文</p>");
        assertThat(persisted.getContentStorageKey()).isNull();
        assertThat(persisted.getContentSizeBytes()).isPositive();
        assertThat(persisted.getSourceUpdatedTime()).isNotNull();
        assertThat(persisted.getContentFingerprint()).isNotBlank();
        JsonNode contentEvidence = JsonPayloads.parseJson(persisted.getMetaJson()).path("contentEvidence");
        assertThat(contentEvidence.path("status").asText()).isEqualTo("ready");
        assertThat(contentEvidence.path("source").asText()).isEqualTo("feed-content");
        assertThat(contentEvidence.path("extractor").asText()).isEqualTo("rome-feed");
    }

    @Test
    void rssSourceKindStillPersistsFeedEvidenceWhenExecutionModeIsAdapter() {
        AtomicReference<TbInspirationChannelItem> insertedItem = captureChannelItemBatch();
        TbInspirationChannel channel = subscriptionChannel();
        channel.setSourceKind("rss");
        channel.setCollectMode("adapter");

        service().persistFetchedItems(
                channel,
                8108L,
                List.of(withContent(
                        fetchedItem(),
                        "html",
                        "<p>RSS 来源提供的正文</p>",
                        "2026-07-11T13:00:00Z"
                ))
        );

        JsonNode contentEvidence = JsonPayloads.parseJson(insertedItem.get().getMetaJson()).path("contentEvidence");
        assertThat(contentEvidence.path("status").asText()).isEqualTo("ready");
        assertThat(contentEvidence.path("source").asText()).isEqualTo("feed-content");
    }

    @Test
    void hotlistPersistsTrustedSummaryEquivalentContent() {
        AtomicReference<TbInspirationChannelItem> insertedItem = captureChannelItemBatch();
        HotspotFetchedItem source = fetchedItem();

        service().persistFetchedItems(
                hotlistChannel(),
                8107L,
                List.of(withContent(source, "text", source.description(), ""))
        );

        TbInspirationChannelItem persisted = insertedItem.get();
        assertThat(persisted.getSummary()).isEqualTo("文章摘要");
        assertThat(persisted.getContentFormat()).isEqualTo("text");
        assertThat(persisted.getContentBody()).isEqualTo("文章摘要");
        assertThat(persisted.getContentStorageKey()).isNull();
        assertThat(persisted.getContentSizeBytes()).isPositive();
    }

    @Test
    void metricOnlyFeedValueClearsPreviouslyPersistedPseudoContent() {
        HotspotFetchedItem incoming = HotspotTestFixtures.sourceItem(
                "微信公众号文章",
                "微信 24h 热文榜",
                "https://mp.weixin.qq.com/s/example",
                "",
                100_000D,
                "微信公众号文章",
                "",
                false,
                "wechat-1",
                1,
                "10.0万",
                "{}",
                "",
                "",
                "digest-wechat-1"
        );
        TbInspirationChannelItem existing = new TbInspirationChannelItem();
        existing.setId(902L);
        existing.setChannelId(71L);
        existing.setChannelItemKey(new HotspotIdentityService().stableSourceItemKey(
                "openai-news",
                incoming.sourceItemKey(),
                incoming.externalId(),
                incoming.canonicalUrl(),
                incoming.title()
        ));
        existing.setContentFingerprint("old-content");
        existing.setContentFormat("text");
        existing.setContentBody("10.0万");
        existing.setContentSizeBytes(7L);
        existing.setFirstSeenTime(LocalDateTime.of(2026, 7, 1, 8, 0));
        when(channelItemMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(existing));

        service().persistFetchedItems(subscriptionChannel(), 8109L, List.of(incoming));

        assertThat(existing.getSummary()).isEqualTo("微信公众号文章");
        assertThat(existing.getContentFormat()).isEqualTo("none");
        assertThat(existing.getContentBody()).isEmpty();
        assertThat(existing.getContentSizeBytes()).isZero();
    }

    @Test
    void subscriptionPersistsCompleteAuthorAndMediaMetadata() {
        AtomicReference<TbInspirationChannelItem> insertedItem = captureChannelItemBatch();
        HotspotFetchedItem item = fetchedItem().withSourceMetadata(
                List.of(
                        new HotspotSourceAuthorDTO(
                                "OpenAI",
                                "https://example.com/authors/openai",
                                "https://example.com/authors/openai.png"
                        ),
                        new HotspotSourceAuthorDTO("Research Team", "", "")
                ),
                List.of(
                        new HotspotSourceMediaDTO(
                                "image",
                                "https://example.com/cover.png",
                                "feed_cover",
                                "image/png",
                                "",
                                0L,
                                0L,
                                1200,
                                630
                        ),
                        new HotspotSourceMediaDTO(
                                "audio",
                                "https://example.com/audio.mp3",
                                "feed_enclosure",
                                "audio/mpeg",
                                "Audio edition",
                                1024L,
                                30L,
                                0,
                                0
                        )
                )
        );

        service().persistFetchedItems(subscriptionChannel(), 8108L, List.of(item));

        TbInspirationChannelItem persisted = insertedItem.get();
        assertThat(persisted.getAuthor()).isEqualTo("OpenAI");
        assertThat(persisted.getMediaJson())
                .contains("\"type\":\"image\"")
                .contains("\"type\":\"audio\"")
                .contains("\"durationSeconds\":30");
        assertThat(persisted.getMetaJson())
                .contains("\"name\":\"OpenAI\"")
                .contains("\"name\":\"Research Team\"");
        assertThat(persisted.getContentFingerprint()).isNotBlank();
    }

    @Test
    void largeSubscriptionContentIsStoredInObjectStorage() {
        AtomicReference<TbInspirationChannelItem> insertedItem = captureChannelItemBatch();
        when(objectStorageService.uploadBytes(
                any(),
                any(),
                any(),
                any(),
                any()
        )).thenReturn(new ObjectStorageService.StoredObject(
                "object_storage",
                "pipfile/1101000000000911/inspiration/subscription-content/2026/07/12/article.html",
                "",
                "article.html",
                "text/html; charset=utf-8",
                70_000L,
                "digest"
        ));
        String content = "<p>" + "正文".repeat(40_000) + "</p>";

        HotspotPersistenceService.PersistResult result = service().persistFetchedItems(
                subscriptionChannel(),
                8104L,
                List.of(withContent(fetchedItem(), "html", content, "2026-07-11T13:00:00Z"))
        );

        TbInspirationChannelItem persisted = insertedItem.get();
        assertThat(persisted.getContentBody()).isEmpty();
        assertThat(persisted.getContentStorageKey()).startsWith(
                "pipfile/1101000000000911/inspiration/subscription-content/"
        );
        assertThat(persisted.getContentSizeBytes()).isGreaterThan(64L * 1024L);
        assertThat(result.payloadBytes()).isGreaterThanOrEqualTo(persisted.getContentSizeBytes());
        var order = org.mockito.Mockito.inOrder(objectStorageService, hotspotItemMapper);
        order.verify(objectStorageService).uploadBytes(any(), any(), any(), any(), any());
        order.verify(hotspotItemMapper).lockChannelItemKeys(any());
        verify(objectStorageService).uploadBytes(
                org.mockito.ArgumentMatchers.eq(BasicConstant.SYSTEM_WORKSPACE_ID),
                org.mockito.ArgumentMatchers.eq("inspiration/subscription-content"),
                any(),
                org.mockito.ArgumentMatchers.eq("text/html; charset=utf-8"),
                any()
        );
    }

    @Test
    void largeSubscriptionFeedUsesBoundedTransactionsWithoutDroppingItems() {
        when(channelItemMapper.upsertBatch(any())).thenAnswer(invocation ->
                new ArrayList<>((Collection<TbInspirationChannelItem>) invocation.getArgument(0)));
        List<HotspotFetchedItem> rows = java.util.stream.IntStream.range(0, 450).mapToObj(index ->
                HotspotTestFixtures.sourceItem("文章" + index, "订阅", "https://example.com/" + index,
                        "", 0D, "摘要", "2026-07-11T12:00:00Z", false, "item-" + index,
                        index + 1, "", "{}", "作者", "", "digest-" + index)).toList();
        HotspotPersistenceService service = service();
        var manager = org.mockito.Mockito.mock(org.springframework.transaction.PlatformTransactionManager.class);
        when(manager.getTransaction(any())).thenAnswer(invocation -> new org.springframework.transaction.support.SimpleTransactionStatus());
        service.setPersistenceTransactionManager(manager);
        var result = service.persistFetchedItems(subscriptionChannel(), 8110L, rows);
        assertThat(result.fetchedCount()).isEqualTo(450);
        assertThat(result.insertedCount()).isEqualTo(450);
        verify(manager, times(3)).commit(any());
        var batches = org.mockito.ArgumentCaptor.forClass(Collection.class);
        verify(channelItemMapper, times(3)).upsertBatch(batches.capture());
        assertThat(batches.getAllValues().stream().map(Collection::size).toList()).containsExactly(200, 200, 50);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void concurrentRuntimeUpdateRereadsVersionInFreshTransaction(boolean conflictsAgain) {
        var service = service();
        var channel = subscriptionChannel();
        var rows = List.of(fetchedItem());
        var stored = new AtomicReference<TbInspirationChannelItem>();
        when(channelItemMapper.upsertBatch(any())).thenAnswer(invocation -> {
            Collection<TbInspirationChannelItem> items = invocation.getArgument(0);
            stored.set(items.iterator().next());
            return List.copyOf(items);
        });
        service.persistFetchedItems(channel, 8110L, rows);

        var version = new java.util.concurrent.atomic.AtomicLong(1);
        when(channelItemMapper.selectList(any(LambdaQueryWrapper.class))).thenAnswer(invocation -> {
            var snapshot = new TbInspirationChannelItem();
            org.springframework.beans.BeanUtils.copyProperties(stored.get(), snapshot);
            snapshot.setVersion(version.get());
            return List.of(snapshot);
        });
        org.mockito.Mockito.doAnswer(invocation -> {
            Collection<TbInspirationChannelItem> items = invocation.getArgument(0);
            long expected = version.getAndIncrement();
            assertThat(items).singleElement().extracting(TbInspirationChannelItem::getVersion).isEqualTo(expected);
            return expected == 1 || conflictsAgain ? List.of() : List.copyOf(items);
        }).when(channelItemMapper).updateRuntimeBatch(any());
        var manager = org.mockito.Mockito.mock(org.springframework.transaction.PlatformTransactionManager.class);
        when(manager.getTransaction(any())).thenAnswer(invocation -> new org.springframework.transaction.support.SimpleTransactionStatus());
        service.setPersistenceTransactionManager(manager);
        if (conflictsAgain) {
            assertThatThrownBy(() -> service.persistFetchedItems(channel, 8110L, rows))
                    .isInstanceOf(org.springframework.dao.OptimisticLockingFailureException.class);
            verify(manager, times(2)).rollback(any());
            verify(manager, never()).commit(any());
        } else {
            assertThat(service.persistFetchedItems(channel, 8110L, rows).unchangedCount()).isOne();
            var order = inOrder(manager);
            order.verify(manager).rollback(any());
            order.verify(manager).commit(any());
        }
        verify(channelItemMapper, times(2)).updateRuntimeBatch(any());
    }

    @ParameterizedTest
    @CsvSource({"false,partial_failed", "true,canceled"})
    void secondBatchFailurePreservesCommittedProgressInTheTerminalResult(boolean canceled, String expectedStatus) {
        TbInspirationChannel channel = subscriptionChannel();
        channel.setFetchCheckpointJson("{\"etag\":\"old\"}");
        when(channelMapper.selectById(channel.getId())).thenReturn(channel);
        HotspotPersistenceService service = service();
        var run = service.startRun(channel, new HotspotCollectExecutionContext(9001L, 11L, 100L, "schedule"));
        when(collectRecordMapper.selectById(run.getId())).thenReturn(run);
        var manager = org.mockito.Mockito.mock(org.springframework.transaction.PlatformTransactionManager.class);
        when(manager.getTransaction(any())).thenAnswer(invocation -> new org.springframework.transaction.support.SimpleTransactionStatus());
        service.setPersistenceTransactionManager(manager);
        var writes = new java.util.concurrent.atomic.AtomicInteger();
        when(channelItemMapper.upsertBatch(any())).thenAnswer(invocation -> {
            if (writes.incrementAndGet() == 2) throw new IllegalStateException("second batch failed");
            return new ArrayList<>((Collection<TbInspirationChannelItem>) invocation.getArgument(0));
        });
        org.mockito.Mockito.doAnswer(invocation -> {
            // 首批提交前，采集记录已在同一个事务中更新。
            assertThat(run.getFetchedCount()).isEqualTo(200);
            assertThat(run.getInsertedCount()).isEqualTo(200);
            verify(collectRecordMapper).updateById(run);
            return null;
        }).when(manager).commit(any());
        List<HotspotFetchedItem> rows = java.util.stream.IntStream.range(0, 450).mapToObj(index ->
                HotspotTestFixtures.sourceItem("文章" + index, "订阅", "https://example.com/" + index,
                        "", 0D, "摘要", "2026-07-11T12:00:00Z", false, "item-" + index,
                        index + 1, "", "{}", "作者", "", "digest-" + index)).toList();

        assertThatThrownBy(() -> service.persistFetchedItems(channel, run, rows, false))
                .isInstanceOf(IllegalStateException.class).hasMessage("second batch failed");
        var result = canceled
                ? service.markRunCanceled(run, HotspotPersistenceService.PersistResult.empty(), null, "取消")
                : service.markRunFailed(run, "fixture_failure", "second batch failed");

        verify(manager).commit(any());
        verify(manager).rollback(any());
        assertThat(result.fetchedCount()).isEqualTo(200);
        assertThat(result.insertedCount()).isEqualTo(200);
        assertThat(run.getStatus()).isEqualTo(expectedStatus);
        assertThat(run.getFetchedCount()).isEqualTo(200);
        assertThat(run.getInsertedCount()).isEqualTo(200);
        assertThat(channel.getFetchCheckpointJson()).isEqualTo("{\"etag\":\"old\"}");
    }

    @Test
    void stagedLargeBodyIsDeletedIfDatabaseLockFails() {
        when(objectStorageService.uploadBytes(any(), any(), any(), any(), any())).thenReturn(
                new ObjectStorageService.StoredObject("object_storage", "staged/body.html", "", "body.html",
                        "text/html", 70000L, "digest"));
        org.mockito.Mockito.doThrow(new IllegalStateException("lock failed")).when(hotspotItemMapper).lockChannelItemKeys(any());
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service().persistFetchedItems(subscriptionChannel(),
                8111L, List.of(withContent(fetchedItem(), "html", "正文".repeat(40000), ""))))
                .isInstanceOf(IllegalStateException.class);
        verify(objectStorageService).deleteTrustedObject("staged/body.html");
    }

    @Test
    void changedSmallContentDeletesPreviousLargeObjectOnlyAfterCommit() {
        String previousStorageKey =
                "pipfile/1101000000000101/inspiration/subscription-content/2026/07/01/article.html";
        TbInspirationChannelItem existing = new TbInspirationChannelItem();
        existing.setId(901L);
        existing.setChannelId(71L);
        HotspotFetchedItem changedItem = withContent(
                fetchedItem(),
                "html",
                "<p>更新后的短正文</p>",
                "2026-07-12T08:00:00Z"
        );
        existing.setChannelItemKey(new HotspotIdentityService().stableSourceItemKey(
                "openai-news",
                changedItem.sourceItemKey(),
                changedItem.externalId(),
                changedItem.canonicalUrl().isBlank() ? changedItem.url() : changedItem.canonicalUrl(),
                changedItem.title()
        ));
        existing.setContentFingerprint("old-content");
        existing.setContentStorageKey(previousStorageKey);
        existing.setContentBody("");
        existing.setFirstSeenTime(LocalDateTime.of(2026, 7, 1, 8, 0));
        when(channelItemMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(existing));

        TransactionSynchronizationManager.initSynchronization();
        try {
            service().persistFetchedItems(
                    subscriptionChannel(),
                    8105L,
                    List.of(changedItem)
            );

            assertThat(existing.getContentBody()).isEqualTo("<p>更新后的短正文</p>");
            assertThat(existing.getContentStorageKey()).isNull();
            verify(objectStorageService, never()).deleteTrustedObject(previousStorageKey);
            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(synchronization ->
                            synchronization.afterCompletion(TransactionSynchronization.STATUS_COMMITTED));
            verify(objectStorageService).deleteTrustedObject(previousStorageKey);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void successfulAuthoritativeRunAdvancesBothChannelPointers() {
        TbInspirationChannel channel = hotlistChannel();
        channel.setFetchCheckpointJson("{\"etag\":\"old\"}");
        when(channelMapper.selectById(72L)).thenReturn(channel);
        TbInspirationCollectRecord run = runningRecord(8201L, 72L);
        run.setChannelConfigHash(channel.getConfigHash());
        run.setInputCheckpointJson("{\"etag\":\"old\"}");

        service().markRunSuccess(
                run,
                new HotspotPersistenceService.PersistResult(3, 3, 0, 1, 1, 1, 3, 0, 0, 3, 1024L),
                true,
                new HotspotFetchResult(
                        "weibo-hot",
                        "微博热搜",
                        "",
                        List.of(),
                        false,
                        false,
                        "",
                        "",
                        "",
                        "digest",
                        "{\"outputCheckpoint\":{\"etag\":\"new\"}}"
                )
        );

        ArgumentCaptor<TbInspirationChannel> channelCaptor = ArgumentCaptor.forClass(TbInspirationChannel.class);
        verify(channelMapper).updateById(channelCaptor.capture());
        assertThat(channelCaptor.getValue().getLastCollectRecordId()).isEqualTo(8201L);
        assertThat(channelCaptor.getValue().getLastSnapshotCollectRecordId()).isEqualTo(8201L);
        assertThat(channelCaptor.getValue().getFetchCheckpointJson()).contains("\"etag\":\"new\"");
        assertThat(channelCaptor.getValue().getNextCollectTime()).isNotNull();
        assertThat(channelCaptor.getValue().getManualRequired()).isFalse();
    }

    @Test
    void incompleteHotlistSnapshotDoesNotGenerateOffBoardObservations() {
        HotspotPersistenceService.PersistResult result = service().persistFetchedItems(
                hotlistChannel(),
                8202L,
                List.of(),
                false
        );

        assertThat(result.observationCount()).isZero();
        verify(channelItemMapper, never()).selectList(any(LambdaQueryWrapper.class));
        verify(observationMapper, never()).upsertBatch(any());
    }

    @ParameterizedTest
    @CsvSource({
            "restricted,allowed,retry,1,active,false",
            "active,allowed,retry,1,active,false",
            "restricted,allowed,retry,0,restricted,true",
            "restricted,allowed,manual,1,restricted,true",
            "paused,allowed,retry,1,paused,true",
            "restricted,blocked,retry,1,restricted,true"
    })
    void recoveryOnlyClearsManualStateAfterValidSuccessfulRetry(
            String lifecycle, String compliance, String trigger, int validCount,
            String expectedLifecycle, boolean expectedManual
    ) {
        TbInspirationChannel channel = hotlistChannel();
        channel.setLifecycleStatus(lifecycle);
        channel.setComplianceStatus(compliance);
        channel.setConfigStatus("ready");
        channel.setManualRequired(true);
        when(channelMapper.selectById(72L)).thenReturn(channel);
        TbInspirationCollectRecord run = runningRecord(8201L, 72L);
        run.setTriggerType(trigger);
        if ("retry".equals(trigger)) {
            channel.setRecoveryRepairJobId(run.getJobId());
            channel.setRecoveryRepairConfigHash(
                    com.pip.studio.module.inspiration.service.hotspot.HotspotChannelRecoveryPolicy.configFingerprint(channel));
        }
        var fetched = new HotspotFetchResult("weibo-hot", "微博热搜", "", List.of(),
                false, false, "", "", "", "digest", "{}");
        service().markRunSuccess(run,
                new HotspotPersistenceService.PersistResult(validCount, validCount, 0, 0, 0, validCount, 0, 0, 0, 0, 0L),
                false, fetched);
        verify(channelMapper).updateById(any(TbInspirationChannel.class));
        assertThat(channel.getLifecycleStatus()).isEqualTo(expectedLifecycle);
        assertThat(channel.getManualRequired()).isEqualTo(expectedManual);
    }

    @Test
    void staleConfigResultsNeverUpdateCurrentChannelGovernanceOrCursor() {
        TbInspirationChannel channel = hotlistChannel();
        channel.setLifecycleStatus("paused");
        channel.setFetchCheckpointJson("{\"etag\":\"new-config\"}");
        when(channelMapper.selectById(72L)).thenReturn(channel);
        TbInspirationCollectRecord success = runningRecord(8201L, 72L);
        success.setChannelConfigHash("old-config");
        service().markRunSuccess(success, HotspotPersistenceService.PersistResult.empty(), false, null);
        TbInspirationCollectRecord failure = runningRecord(8202L, 72L);
        failure.setChannelConfigHash("old-config");
        service().markRunFailed(failure, "14003", "旧请求失败");
        verify(channelMapper, never()).updateById(any(TbInspirationChannel.class));
        assertThat(channel.getLifecycleStatus()).isEqualTo("paused");
        assertThat(channel.getFetchCheckpointJson()).contains("new-config");
    }

    @Test
    void failedRepairPreservesManualRestrictionEvenBeforeFailureThreshold() {
        TbInspirationChannel channel = hotlistChannel();
        channel.setLifecycleStatus("restricted");
        channel.setManualRequired(true);
        when(channelMapper.selectById(72L)).thenReturn(channel);
        service().markRunFailed(runningRecord(8201L, 72L), "14003", "来源仍不可用");
        assertThat(channel.getLifecycleStatus()).isEqualTo("restricted");
        assertThat(channel.getManualRequired()).isTrue();
    }

    @Test
    void duplicateItemsInOneBatchAreSkippedBeforeBatchPersistence() {
        when(channelItemMapper.upsertBatch(any())).thenAnswer(invocation ->
                new ArrayList<>((Collection<TbInspirationChannelItem>) invocation.getArgument(0)));

        HotspotPersistenceService.PersistResult result = service().persistFetchedItems(
                subscriptionChannel(),
                8204L,
                List.of(fetchedItem(), fetchedItem())
        );

        assertThat(result.fetchedCount()).isEqualTo(2);
        assertThat(result.validCount()).isEqualTo(1);
        assertThat(result.skippedCount()).isEqualTo(1);
        assertThat(result.insertedCount()).isEqualTo(1);
        assertThat(result.observationCount()).isEqualTo(1);

        ArgumentCaptor<Collection<TbInspirationChannelItem>> itemCaptor = collectionCaptor();
        verify(channelItemMapper).upsertBatch(itemCaptor.capture());
        assertThat(itemCaptor.getValue()).hasSize(1);
        ArgumentCaptor<Collection<TbInspirationItemObservation>> observationCaptor = collectionCaptor();
        verify(observationMapper).upsertBatch(observationCaptor.capture());
        assertThat(observationCaptor.getValue()).hasSize(1);
    }

    @Test
    void explicitSourceDeletionClosesExistingFactAndWritesTerminalObservation() {
        TbInspirationChannelItem existing = existingHotlistItem();
        TbHotspotItem hotspot = existingHotspot(existing);
        when(channelItemMapper.selectRemovalCandidates(anyLong(), any(), any(), any()))
                .thenReturn(List.of(existing));
        when(channelItemMapper.selectBatchIds(any())).thenReturn(List.of(existing));
        when(channelItemMapper.upsertBatch(any())).thenAnswer(invocation ->
                new ArrayList<>((Collection<TbInspirationChannelItem>) invocation.getArgument(0)));
        when(hotspotItemMapper.selectBySourceChannelItemIds(any())).thenReturn(List.of(hotspot));

        HotspotPersistenceService.PersistResult result = service().persistFetchedItems(
                hotlistChannel(),
                8210L,
                List.of(fetchedItem().withSourceLifecycle(HotspotFetchedItem.SOURCE_LIFECYCLE_DELETED)),
                false
        );

        assertThat(result.validCount()).isEqualTo(1);
        assertThat(result.updatedCount()).isEqualTo(1);
        assertThat(result.observationCount()).isEqualTo(1);
        assertThat(existing.getPresenceStatus()).isEqualTo("deleted");
        assertThat(existing.getCurrentRankNo()).isZero();
        assertThat(existing.getHeatScore()).isZero();
        assertThat(existing.getMetaJson()).contains("\"status\":\"deleted\"");
        verify(hotspotItemMapper).upsertBatch(any());
        assertThat(hotspot.getChannelCoverageCount()).isZero();
        assertThat(hotspot.getPlatformCoverageCount()).isZero();
        assertThat(hotspot.getDisplayStatus()).isEqualTo("deleted");
        assertThat(hotspot.getHeatScore()).isZero();

        ArgumentCaptor<Collection<TbInspirationItemObservation>> observationCaptor = collectionCaptor();
        verify(observationMapper).upsertBatch(observationCaptor.capture());
        TbInspirationItemObservation observation = observationCaptor.getValue().iterator().next();
        assertThat(observation.getHitInRecord()).isTrue();
        assertThat(observation.getObservationStatus()).isEqualTo("deleted");
        assertThat(observation.getObservationReason()).isEqualTo("explicit_source_deleted");
        assertThat(observation.getRankNo()).isNull();
        assertThat(observation.getHeatScore()).isZero();

        ArgumentCaptor<List<HotspotDiscoveredDTO>> eventCaptor = listCaptor();
        verify(discoveryEventPublisher).publishAfterCommit(eventCaptor.capture());
        HotspotDiscoveredDTO event = eventCaptor.getValue().getFirst();
        assertThat(event.changeType()).isEqualTo("deleted");
        assertThat(event.contentChanged()).isFalse();
        assertThat(event.provenance()).contains("\"sourceLifecycle\":\"deleted\"");
    }

    @Test
    void unmatchedSourceDeletionIsSkippedWithoutCreatingPlaceholderFact() {
        when(channelItemMapper.selectRemovalCandidates(anyLong(), any(), any(), any()))
                .thenReturn(List.of());

        HotspotPersistenceService.PersistResult result = service().persistFetchedItems(
                hotlistChannel(),
                8211L,
                List.of(fetchedItem().withSourceLifecycle(HotspotFetchedItem.SOURCE_LIFECYCLE_DELETED)),
                false
        );

        assertThat(result.fetchedCount()).isEqualTo(1);
        assertThat(result.validCount()).isZero();
        assertThat(result.skippedCount()).isEqualTo(1);
        verify(channelItemMapper, never()).upsertBatch(any());
        verify(observationMapper, never()).upsertBatch(any());
        verify(discoveryEventPublisher, never()).publishAfterCommit(any());
    }

    @Test
    void usableSourceWithFailedPersistenceRecoversChannelWithoutAdvancingCheckpoint() {
        TbInspirationChannel channel = hotlistChannel();
        channel.setLifecycleStatus("active");
        channel.setComplianceStatus("allowed");
        channel.setConfigStatus("ready");
        channel.setRecoveryStatus("self_healing");
        channel.setFetchCheckpointJson("{\"etag\":\"before\"}");
        when(channelMapper.selectById(72L)).thenReturn(channel);
        var run = runningRecord(8201L, 72L);
        var fetched = new HotspotFetchResult("weibo-hot", "微博热搜", "", List.of(fetchedItem()),
                false, false, "", "", "", "digest", "{}");
        service().markRunFailed(run, "14002", "热点版本已变化", 0, "{}", fetched);
        assertThat(run.getStatus()).isEqualTo("failed");
        assertThat(run.getRiskType()).isEqualTo("persistence_failure");
        assertThat(channel.getRecoveryStatus()).isEqualTo("observing");
        assertThat(channel.getFetchCheckpointJson()).isEqualTo("{\"etag\":\"before\"}");
        assertThat(channel.getLastSnapshotCollectRecordId()).isNull();
    }

    @Test
    void repeatedPartialFailuresExhaustHotlistSelfHealingWithoutChangingLifecycle() {
        TbInspirationChannel channel = hotlistChannel();
        channel.setRecoveryStatus("self_healing");
        channel.setRecoveryIncidentId("incident-1");
        channel.setRecoveryFailureCount(4);
        when(channelMapper.selectById(72L)).thenReturn(channel);
        TbInspirationCollectRecord run = partialFailedRecord(6L);
        run.setChannelId(72L);
        run.setInputCheckpointJson("{\"etag\":\"old\"}");

        service().markRunPartialFailed(
                run,
                HotspotPersistenceService.PersistResult.empty(),
                null,
                "partial_collect_failure",
                "连续只获得部分结果"
        );

        ArgumentCaptor<TbInspirationChannel> channelCaptor = ArgumentCaptor.forClass(TbInspirationChannel.class);
        verify(channelMapper).updateById(channelCaptor.capture());
        TbInspirationChannel updated = channelCaptor.getValue();
        assertThat(updated.getLastCollectRecordId()).isEqualTo(6L);
        assertThat(updated.getLastSnapshotCollectRecordId()).isNull();
        assertThat(updated.getFetchCheckpointJson()).isEqualTo("{}");
        assertThat(updated.getManualRequired()).isTrue();
        assertThat(updated.getRecoveryStatus()).isEqualTo("pending_operator");
        assertThat(updated.getLifecycleStatus()).isEqualTo("active");
        assertThat(updated.getNextCollectTime()).isNotNull();
    }

    @Test
    void repeatedFailuresExhaustHotlistSelfHealingWithoutChangingLifecycle() {
        TbInspirationChannel channel = hotlistChannel();
        channel.setRecoveryStatus("self_healing");
        channel.setRecoveryIncidentId("incident-1");
        channel.setRecoveryFailureCount(4);
        when(channelMapper.selectById(72L)).thenReturn(channel);
        TbInspirationCollectRecord run = failedRecord(6L);
        run.setChannelId(72L);

        service().markRunFailed(run, "UPSTREAM_TIMEOUT", "上游连续失败");

        ArgumentCaptor<TbInspirationChannel> channelCaptor = ArgumentCaptor.forClass(TbInspirationChannel.class);
        verify(channelMapper).updateById(channelCaptor.capture());
        TbInspirationChannel updated = channelCaptor.getValue();
        assertThat(updated.getLastCollectRecordId()).isEqualTo(6L);
        assertThat(updated.getManualRequired()).isTrue();
        assertThat(updated.getRecoveryStatus()).isEqualTo("pending_operator");
        assertThat(updated.getLifecycleStatus()).isEqualTo("active");
        assertThat(updated.getNextCollectTime()).isNotNull();
    }

    @Test
    void repeatedFailuresStillRequireManualInterventionForSubscriptionOnlyChannel() {
        TbInspirationChannel channel = subscriptionChannel();
        channel.setRecoveryStatus("self_healing");
        channel.setRecoveryIncidentId("incident-1");
        channel.setRecoveryFailureCount(4);
        channel.setLifecycleStatus("active");
        channel.setManualRequired(false);
        when(channelMapper.selectById(71L)).thenReturn(channel);
        TbInspirationCollectRecord run = failedRecord(6L);
        run.setChannelId(71L);

        service().markRunFailed(run, "UPSTREAM_TIMEOUT", "上游连续失败");

        ArgumentCaptor<TbInspirationChannel> channelCaptor = ArgumentCaptor.forClass(TbInspirationChannel.class);
        verify(channelMapper).updateById(channelCaptor.capture());
        TbInspirationChannel updated = channelCaptor.getValue();
        assertThat(updated.getManualRequired()).isTrue();
        assertThat(updated.getRecoveryStatus()).isEqualTo("pending_operator");
        assertThat(updated.getLifecycleStatus()).isEqualTo("active");
    }

    @Test
    void repeatedFailuresStopRetryingEvenWhenSubscriptionHasReadableHistory() {
        TbInspirationChannel channel = subscriptionChannel();
        channel.setRecoveryStatus("self_healing");
        channel.setRecoveryIncidentId("incident-1");
        channel.setRecoveryFailureCount(4);
        channel.setLifecycleStatus("active");
        channel.setManualRequired(false);
        when(channelMapper.selectById(71L)).thenReturn(channel);
        TbInspirationCollectRecord run = failedRecord(6L);
        run.setChannelId(71L);

        service().markRunFailed(run, "UPSTREAM_TIMEOUT", "上游短时连续失败");

        ArgumentCaptor<TbInspirationChannel> channelCaptor = ArgumentCaptor.forClass(TbInspirationChannel.class);
        verify(channelMapper).updateById(channelCaptor.capture());
        TbInspirationChannel updated = channelCaptor.getValue();
        assertThat(updated.getManualRequired()).isTrue();
        assertThat(updated.getRecoveryStatus()).isEqualTo("pending_operator");
        assertThat(updated.getLifecycleStatus()).isEqualTo("active");
        verify(channelItemMapper, never()).delete(any(LambdaQueryWrapper.class));
    }

    @Test
    void canceledRunUsesTerminalStatusWithoutAdvancingCheckpointOrSnapshot() {
        TbInspirationChannel channel = hotlistChannel();
        channel.setFetchCheckpointJson("{\"etag\":\"old\"}");
        channel.setLastSnapshotCollectRecordId(7001L);
        when(channelMapper.selectById(72L)).thenReturn(channel);
        TbInspirationCollectRecord run = runningRecord(8203L, 72L);
        run.setInputCheckpointJson("{\"etag\":\"old\"}");

        service().markRunCanceled(
                run,
                HotspotPersistenceService.PersistResult.empty(),
                new HotspotFetchResult(
                        "weibo-hot",
                        "微博热搜",
                        "",
                        List.of(),
                        false,
                        false,
                        "",
                        "",
                        "",
                        "digest",
                        "{\"outputCheckpoint\":{\"etag\":\"new\"}}"
                ),
                "用户取消任务"
        );

        ArgumentCaptor<TbInspirationCollectRecord> recordCaptor =
                ArgumentCaptor.forClass(TbInspirationCollectRecord.class);
        verify(collectRecordMapper).updateById(recordCaptor.capture());
        TbInspirationCollectRecord updatedRecord = recordCaptor.getValue();
        assertThat(updatedRecord.getStage()).isEqualTo("completed");
        assertThat(updatedRecord.getStatus()).isEqualTo("canceled");
        assertThat(updatedRecord.getStatusReason()).isNotEqualTo("none");
        assertThat(updatedRecord.getSnapshotAuthoritative()).isFalse();
        assertThat(updatedRecord.getOutputCheckpointJson()).contains("\"etag\":\"new\"");

        ArgumentCaptor<TbInspirationChannel> channelCaptor = ArgumentCaptor.forClass(TbInspirationChannel.class);
        verify(channelMapper).updateById(channelCaptor.capture());
        TbInspirationChannel updatedChannel = channelCaptor.getValue();
        assertThat(updatedChannel.getLastCollectRecordId()).isEqualTo(8203L);
        assertThat(updatedChannel.getLastSnapshotCollectRecordId()).isEqualTo(7001L);
        assertThat(updatedChannel.getFetchCheckpointJson()).isEqualTo("{\"etag\":\"old\"}");
    }

    @Test
    void staleExecutionTokenCannotAdvanceChannelCheckpoint() {
        TbInspirationCollectRecord run = runningRecord(8301L, 72L);
        when(collectRecordMapper.lockCollectExecution(
                run.getId(),
                run.getJobId(),
                run.getExecutionToken()
        )).thenReturn(null);

        assertThatThrownBy(() -> service().markRunSuccess(
                run,
                HotspotPersistenceService.PersistResult.empty(),
                true
        )).isInstanceOf(com.pip.studio.module.inspiration.service.hotspot.HotspotExecutionFencedException.class);

        verify(channelMapper, never()).updateById(any(TbInspirationChannel.class));
        verify(collectRecordMapper, never()).updateById(any(TbInspirationCollectRecord.class));
    }

    private HotspotPersistenceService service() {
        return new HotspotPersistenceService(
                hotspotItemMapper,
                platformMapper,
                channelMapper,
                channelItemMapper,
                collectRecordMapper,
                observationMapper,
                null,
                null,
                null,
                new HotspotIdentityService(),
                null,
                new HotspotTrendSnapshotCalculator(),
                new InspirationMediaCodec(),
                new PersistenceExecutionSnapshotFactory(null, platformMapper, new HotspotIdentityService()),
                objectStorageService,
                new HotspotAdaptiveRefreshPolicy(Clock.systemUTC()),
                discoveryEventPublisher,
                Clock.systemUTC()
        );
    }

    private AtomicReference<TbInspirationChannelItem> captureChannelItemBatch() {
        AtomicReference<TbInspirationChannelItem> captured = new AtomicReference<>();
        when(channelItemMapper.upsertBatch(any())).thenAnswer(invocation -> {
            List<TbInspirationChannelItem> items =
                    new ArrayList<>((Collection<TbInspirationChannelItem>) invocation.getArgument(0));
            if (!items.isEmpty()) {
                captured.set(items.getFirst());
            }
            return items;
        });
        return captured;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static <T> ArgumentCaptor<Collection<T>> collectionCaptor() {
        return (ArgumentCaptor) ArgumentCaptor.forClass(Collection.class);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static <T> ArgumentCaptor<List<T>> listCaptor() {
        return (ArgumentCaptor) ArgumentCaptor.forClass(List.class);
    }

    private TbInspirationChannel subscriptionChannel() {
        TbInspirationChannel channel = baseChannel(71L, "openai-news");
        channel.setHotlistEnabled(false);
        channel.setSubscriptionEnabled(true);
        channel.setSourceScope("system");
        channel.setPlatformId(1001L);
        return channel;
    }

    private TbInspirationChannel hotlistChannel() {
        TbInspirationChannel channel = baseChannel(72L, "weibo-hot");
        channel.setHotlistEnabled(true);
        channel.setSubscriptionEnabled(false);
        channel.setPlatformId(1002L);
        channel.setRefreshIntervalSeconds(120);
        channel.setLifecycleStatus("active");
        channel.setManualRequired(false);
        return channel;
    }

    private TbInspirationChannel baseChannel(Long id, String channelKey) {
        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setId(id);
        channel.setChannelKey(channelKey);
        channel.setChannelName(channelKey);
        channel.setCollectMode("rss");
        channel.setAuthMode("none");
        channel.setConfigJson("{}");
        channel.setConfigHash("a".repeat(64));
        channel.setConfigSchemaVersion("inspiration-channel-v1");
        channel.setFetchCheckpointJson("{}");
        return channel;
    }

    private HotspotFetchedItem fetchedItem() {
        return fetchedItem(1);
    }

    private HotspotFetchedItem fetchedItem(int index) {
        return HotspotTestFixtures.sourceItem(
                "OpenAI 发布新模型 " + index,
                "OpenAI News",
                "https://example.com/openai-model/" + index,
                "https://example.com/cover.png",
                0D,
                0D,
                HotspotFetchedItem.HEAT_SIGNAL_MISSING_METRIC,
                0D,
                "文章摘要",
                "2026-07-11T12:00:00Z",
                false,
                "openai-model-" + index,
                0,
                "",
                "{}",
                "OpenAI",
                "",
                "digest-" + index
        );
    }

    private HotspotFetchedItem withContent(
            HotspotFetchedItem item,
            String contentFormat,
            String contentBody,
            String sourceUpdatedAt
    ) {
        return new HotspotFetchedItem(
                item.title(),
                item.source(),
                item.platformKey(),
                item.sourceKey(),
                item.boardKey(),
                item.collectionMode(),
                item.timeWindow(),
                item.region(),
                item.language(),
                item.mediaType(),
                item.sourceItemKey(),
                item.url(),
                item.canonicalUrl(),
                item.finalUrl(),
                item.clickUrl(),
                item.imageUrl(),
                item.coverSource(),
                item.coverConfidence(),
                item.coverFallbackReason(),
                item.hot(),
                item.rawHeatValue(),
                item.heatSignalType(),
                item.heatConfidence(),
                item.description(),
                item.publishedAt(),
                item.publishedAtRawText(),
                item.publishedAtSource(),
                item.publishedAtPrecision(),
                item.publishedAtConfidence(),
                item.observedAt(),
                item.capturedAt(),
                item.sourceTimezone(),
                item.queryMatched(),
                item.externalId(),
                item.rankNo(),
                item.rankConfidence(),
                item.sourceTopN(),
                item.rawHeatText(),
                item.metricType(),
                item.metricUnit(),
                item.metricConfidence(),
                item.metricJson(),
                item.author(),
                item.mobileUrl(),
                item.extractPathJson(),
                item.fieldCoverageJson(),
                item.rawPayloadDigest(),
                contentFormat,
                contentBody,
                sourceUpdatedAt,
                item.authors(),
                item.media(),
                item.sourceLifecycle()
        );
    }

    private TbInspirationChannelItem existingHotlistItem() {
        HotspotFetchedItem item = fetchedItem();
        TbInspirationChannelItem existing = new TbInspirationChannelItem();
        existing.setId(9201L);
        existing.setChannelId(72L);
        existing.setChannelItemKey(new HotspotIdentityService().stableSourceItemKey(
                "weibo-hot",
                item.sourceItemKey(),
                item.externalId(),
                item.canonicalUrl(),
                item.title()
        ));
        existing.setExternalId(item.externalId());
        existing.setTitle(item.title());
        existing.setSummary(item.description());
        existing.setContentFingerprint("existing-content-fingerprint");
        existing.setTitleFingerprint("existing-title-fingerprint");
        existing.setCanonicalUrl(item.canonicalUrl());
        existing.setCanonicalUrlHash(new HotspotIdentityService().sha256(item.canonicalUrl()));
        existing.setPresenceStatus("active");
        existing.setCurrentRankNo(1);
        existing.setHeatAvailable(true);
        existing.setCurrentRawHeatText("1000");
        existing.setCurrentRawHeatValue(new BigDecimal("1000"));
        existing.setHeatScore(new BigDecimal("1000"));
        existing.setFirstSeenTime(LocalDateTime.of(2026, 7, 10, 8, 0));
        existing.setLastSeenTime(LocalDateTime.of(2026, 7, 11, 8, 0));
        existing.setContentChangedTime(existing.getFirstSeenTime());
        existing.setMetricJson("{\"hot\":1000}");
        existing.setMetaJson("{}");
        return existing;
    }

    private TbHotspotItem existingHotspot(TbInspirationChannelItem channelItem) {
        TbHotspotItem hotspot = new TbHotspotItem();
        hotspot.setId(9301L);
        hotspot.setHotspotKey("hotspot-key");
        hotspot.setItemFingerprint("hotspot-fingerprint");
        hotspot.setTitleFingerprint(channelItem.getTitleFingerprint());
        hotspot.setTitle(channelItem.getTitle());
        hotspot.setSummary(channelItem.getSummary());
        hotspot.setPrimaryChannelItemId(channelItem.getId());
        hotspot.setSourceChannelItemIdsJson("[" + channelItem.getId() + "]");
        hotspot.setHeatScore(channelItem.getHeatScore());
        hotspot.setHeatScoreTime(channelItem.getLastSeenTime());
        hotspot.setChannelCoverageCount(1);
        hotspot.setPlatformCoverageCount(1);
        hotspot.setTrendStatus("stable");
        hotspot.setDisplayStatus("active");
        hotspot.setSuppressionReason("none");
        return hotspot;
    }

    private TbInspirationCollectRecord failedRecord(Long id) {
        TbInspirationCollectRecord record = new TbInspirationCollectRecord();
        record.setId(id);
        record.setJobId(90_000L + id);
        record.setExecutionToken("token-" + id);
        record.setStatus("failed");
        record.setChannelConfigHash("a".repeat(64));
        return record;
    }

    private TbInspirationCollectRecord partialFailedRecord(Long id) {
        TbInspirationCollectRecord record = new TbInspirationCollectRecord();
        record.setId(id);
        record.setJobId(90_000L + id);
        record.setExecutionToken("token-" + id);
        record.setStatus("partial_failed");
        record.setChannelConfigHash("a".repeat(64));
        return record;
    }

    private TbInspirationCollectRecord runningRecord(Long id, Long channelId) {
        TbInspirationCollectRecord record = new TbInspirationCollectRecord();
        record.setId(id);
        record.setChannelId(channelId);
        record.setJobId(90_000L + id);
        record.setExecutionToken("token-" + id);
        record.setStatus("running");
        record.setChannelConfigHash("a".repeat(64));
        return record;
    }

    private void initTableInfo(Class<?> entityType) {
        if (TableInfoHelper.getTableInfo(entityType) == null) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), entityType);
        }
    }
}
