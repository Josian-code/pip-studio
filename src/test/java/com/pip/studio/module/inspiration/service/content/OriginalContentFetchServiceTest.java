package com.pip.studio.module.inspiration.service.content;

import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.model.form.JobCreateForm;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.external.hotspot.model.dto.HotspotSourceMediaDTO;
import com.pip.studio.module.inspiration.entity.TbHotspotItem;
import com.pip.studio.module.inspiration.entity.TbInspirationChannelItem;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelItemMapper;
import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import com.pip.studio.module.inspiration.model.dto.InspirationCreationRefDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationSubscriptionDetailRow;
import com.pip.studio.module.inspiration.model.vo.InspirationContentFetchVO;
import com.pip.studio.module.inspiration.model.vo.InspirationContentStatusVO;
import com.pip.studio.module.material.service.ObjectStorageService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OriginalContentFetchServiceTest {

    @Mock private TbInspirationChannelItemMapper channelItemMapper;
    @Mock private TbHotspotItemMapper hotspotItemMapper;
    @Mock private WorkspaceService workspaceService;
    @Mock private OriginalContentExtractor extractor;
    @Mock private ObjectStorageService objectStorageService;
    @Mock private JobService jobService;

    @Test
    void activeJobIsReusedAcrossRepeatedNonRssHotspotSubmissions() {
        prepareHotspot("{\"contentEvidence\":{\"status\":\"fetching\",\"jobId\":100}}", 0L);
        when(jobService.findJobRef(100L)).thenReturn(job(100L, "queued"));

        InspirationContentFetchVO result = service().submitHotspotSource(context(), 101L, 501L);

        assertThat(result.getJobId()).isEqualTo(100L);
        assertThat(result.getReusedJob()).isTrue();
        verify(jobService).lockJobCreation("inspiration-content-fetch", "10:501");
        verify(jobService, never()).createJobRef(any(), any());
    }

    @Test
    void terminalJobCreatesANewRetryJobForNonRssHotspotSource() {
        prepareHotspot("{\"contentEvidence\":{\"status\":\"failed\",\"jobId\":100}}", 0L);
        when(jobService.findJobRef(100L)).thenReturn(job(100L, "failed"));
        when(jobService.createJobRef(any(), any())).thenReturn(job(101L, "queued"));

        InspirationContentFetchVO result = service().submitHotspotSource(context(), 101L, 501L);

        ArgumentCaptor<JobCreateForm> form = ArgumentCaptor.forClass(JobCreateForm.class);
        verify(jobService).createJobRef(any(), form.capture());
        assertThat(form.getValue().getJobKey()).endsWith(":after:100");
        assertThat(result.getJobId()).isEqualTo(101L);
        assertThat(result.getReusedJob()).isFalse();
    }

    @Test
    void ordinarySubscriptionReusesExistingFeedArticleContent() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        InspirationSubscriptionDetailRow row = new InspirationSubscriptionDetailRow();
        row.setItemId(501L);
        row.setTitle("文章标题");
        row.setSummary("摘要");
        row.setSourceKind("rss");
        row.setCollectMode("rss");
        row.setContentBody("这是 Feed 已经提供的真实文章正文，包含完整事实和上下文。");
        row.setContentSizeBytes(128L);
        row.setMetaJson("{}");
        when(channelItemMapper.selectReadableSubscriptionDetail(10L, 20L, 501L)).thenReturn(row);

        InspirationContentFetchVO result = service().submit(context(), 501L);

        assertThat(result.getContentStatus()).isEqualTo("ready");
        assertThat(result.getExistingContent()).isTrue();
        verify(jobService, never()).createJobRef(any(), any());
    }

    @Test
    void hotlistRssWithFeedBodyReusesFeedWithoutCreatingPageFetchJob() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        InspirationSubscriptionDetailRow row = new InspirationSubscriptionDetailRow();
        row.setItemId(501L);
        row.setTitle("AP News 标题");
        row.setSummary("AP News 摘要");
        row.setSourceKind("rss");
        row.setCollectMode("adapter");
        row.setContentBody("这是 Feed 已经提供的完整新闻正文，包含足够上下文供用户阅读。");
        row.setMetaJson("{}");
        when(channelItemMapper.selectHotspotSourceDetail(101L, 501L)).thenReturn(row);

        InspirationContentFetchVO result = service().submitHotspotSource(context(), 101L, 501L);

        assertThat(result.getContentStatus()).isEqualTo("ready");
        assertThat(result.getExistingContent()).isTrue();
        verify(jobService, never()).lockJobCreation(any(), any());
        verify(jobService, never()).createJobRef(any(), any());
    }

    @Test
    void hotspotOnlyReferenceResolvesReadableSourceWithoutChangingSubmittedIdentity() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        TbHotspotItem hotspot = new TbHotspotItem();
        hotspot.setId(101L);
        hotspot.setSourceChannelItemIdsJson("[501,502]");
        when(hotspotItemMapper.selectById(101L)).thenReturn(hotspot);

        InspirationSubscriptionDetailRow row = new InspirationSubscriptionDetailRow();
        row.setItemId(502L);
        row.setTitle("热点来源");
        row.setInspirationType("article");
        when(channelItemMapper.selectHotspotSourceDetail(101L, 501L)).thenReturn(null);
        when(channelItemMapper.selectHotspotSourceDetail(101L, 502L)).thenReturn(row);

        InspirationCreationRefDTO result = service().creationReference(context(), 101L, null);

        assertThat(result.hotspotItemId()).isEqualTo(101L);
        assertThat(result.channelItemId()).isNull();
        assertThat(result.title()).isEqualTo("热点来源");
        verify(channelItemMapper).selectHotspotSourceDetail(101L, 502L);
    }

    @Test
    void hotlistRssWithOnlySummaryCreatesPageFetchJobWithHotspotContext() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        InspirationSubscriptionDetailRow row = new InspirationSubscriptionDetailRow();
        row.setItemId(501L);
        row.setTitle("AP News 标题");
        row.setSummary("Feed 只提供了简短摘要，正文需要从原始页面补齐。");
        row.setInspirationType("article");
        row.setSourceKind("rss");
        row.setCollectMode("adapter");
        row.setCanonicalUrl("https://apnews.com/article/501");
        row.setMetaJson("{}");
        when(channelItemMapper.selectHotspotSourceDetail(101L, 501L)).thenReturn(row);
        TbInspirationChannelItem item = new TbInspirationChannelItem();
        item.setId(501L);
        item.setChannelItemKey("source-501");
        item.setContentFingerprint("fingerprint-501");
        item.setMetaJson("{}");
        when(channelItemMapper.selectById(501L)).thenReturn(item);
        when(channelItemMapper.updateById(any(TbInspirationChannelItem.class))).thenReturn(1);
        when(jobService.createJobRef(any(), any())).thenReturn(job(101L, "queued"));

        InspirationContentFetchVO result = service().submitHotspotSource(context(), 101L, 501L);

        ArgumentCaptor<JobCreateForm> form = ArgumentCaptor.forClass(JobCreateForm.class);
        verify(jobService).createJobRef(any(), form.capture());
        assertThat(form.getValue().getInputJson())
                .contains("\"hotspot_item_id\":101")
                .contains("\"item_id\":501");
        assertThat(result.getContentStatus()).isEqualTo("fetching");
    }

    @Test
    void hotspotSourceSubmissionUsesHotspotAssociationInsteadOfSubscriptionFollow() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        InspirationSubscriptionDetailRow row = new InspirationSubscriptionDetailRow();
        row.setItemId(501L);
        row.setTitle("公众号文章");
        row.setSummary("10.0万");
        row.setInspirationType("article");
        row.setSourceKind("html");
        row.setCollectMode("html");
        row.setCanonicalUrl("https://example.com/source-501");
        row.setContentBody("10.0万");
        row.setContentSizeBytes(7L);
        row.setMetaJson("{}");
        when(channelItemMapper.selectHotspotSourceDetail(101L, 501L)).thenReturn(row);
        TbInspirationChannelItem item = new TbInspirationChannelItem();
        item.setId(501L);
        item.setChannelItemKey("source-501");
        item.setContentFingerprint("fingerprint-501");
        item.setMetaJson("{}");
        when(channelItemMapper.selectById(501L)).thenReturn(item);
        when(channelItemMapper.updateById(any(TbInspirationChannelItem.class))).thenReturn(1);
        when(jobService.createJobRef(any(), any())).thenReturn(job(101L, "queued"));

        InspirationContentFetchVO result = service().submitHotspotSource(context(), 101L, 501L);

        assertThat(result.getJobId()).isEqualTo(101L);
        assertThat(result.getExistingContent()).isFalse();
        verify(channelItemMapper, never()).selectReadableSubscriptionDetail(10L, 20L, 501L);
        verify(channelItemMapper, times(2)).selectHotspotSourceDetail(101L, 501L);
    }

    @Test
    void hotspotSourceFetchesOriginalPageWhenOnlySummaryExists() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        InspirationSubscriptionDetailRow row = new InspirationSubscriptionDetailRow();
        row.setItemId(501L);
        row.setTitle("知乎问题");
        row.setSummary("这是知乎热榜已经提供的完整问题背景和说明。");
        row.setInspirationType("article");
        row.setSourceKind("adapter");
        row.setCollectMode("adapter");
        row.setCanonicalUrl("https://www.zhihu.com/question/501");
        row.setContentSizeBytes(0L);
        row.setMetaJson("{\"contentEvidence\":{\"status\":\"failed\"}}");
        when(channelItemMapper.selectHotspotSourceDetail(101L, 501L)).thenReturn(row);
        TbInspirationChannelItem item = new TbInspirationChannelItem();
        item.setId(501L);
        item.setChannelItemKey("source-501");
        item.setContentFingerprint("fingerprint-501");
        item.setMetaJson(row.getMetaJson());
        when(channelItemMapper.selectById(501L)).thenReturn(item);
        when(channelItemMapper.updateById(any(TbInspirationChannelItem.class))).thenReturn(1);
        when(jobService.createJobRef(any(), any())).thenReturn(job(101L, "queued"));

        InspirationContentFetchVO result = service().submitHotspotSource(context(), 101L, 501L);

        assertThat(result.getContentStatus()).isEqualTo("fetching");
        assertThat(result.getExistingContent()).isFalse();
        verify(jobService).createJobRef(any(), any());
    }

    @Test
    void emptyExtractionClearsStaleBodyAndStoredObject() {
        TbInspirationChannelItem item = new TbInspirationChannelItem();
        item.setId(501L);
        item.setChannelItemKey("source-501");
        item.setContentFingerprint("fingerprint-501");
        item.setCanonicalUrl("https://example.com/source-501");
        item.setContentFormat("html");
        item.setContentBody("<img src='https://example.com/logo.png'>");
        item.setContentStorageKey("inspiration/subscription-content/old.html");
        item.setContentSizeBytes(48L);
        item.setMediaJson("{\"schemaVersion\":2,\"items\":[{\"type\":\"image\","
                + "\"sourceUrl\":\"https://example.com/stale-body.jpg\",\"source\":\"page_jsoup\"}]}");
        item.setMetaJson("{\"contentEvidence\":{\"status\":\"ready\"}}");
        when(channelItemMapper.selectById(501L)).thenReturn(item);
        when(channelItemMapper.updateById(any(TbInspirationChannelItem.class))).thenReturn(1);
        when(extractor.extract(item.getCanonicalUrl())).thenReturn(new OriginalContentExtractor.ExtractionResult(
                item.getCanonicalUrl(),
                item.getCanonicalUrl(),
                item.getCanonicalUrl(),
                "文章标题",
                "作者账号",
                "zh-CN",
                "文章摘要",
                "none",
                "",
                0,
                "",
                "https://example.com/logo.png",
                List.of(),
                "jsoup-article-fallback",
                "2",
                BigDecimal.ZERO,
                "empty",
                LocalDateTime.of(2026, 8, 2, 8, 0)
        ));

        InspirationContentStatusVO result = service().executeFetch(501L, "fingerprint-501", 101L);

        assertThat(result.getContentStatus()).isEqualTo("unavailable");
        assertThat(item.getContentFormat()).isEqualTo("none");
        assertThat(item.getContentBody()).isEmpty();
        assertThat(item.getContentStorageKey()).isNull();
        assertThat(item.getContentSizeBytes()).isZero();
        assertThat(item.getMediaJson()).doesNotContain("stale-body.jpg", "page_jsoup");
        verify(objectStorageService).deleteTrustedObject("inspiration/subscription-content/old.html");
    }

    @Test
    void mediaOnlyExtractionPersistsPlayableMediaWithoutFakeTextBody() {
        TbInspirationChannelItem item = new TbInspirationChannelItem();
        item.setId(501L);
        item.setChannelItemKey("source-501");
        item.setContentFingerprint("fingerprint-501");
        item.setCanonicalUrl("https://www.bilibili.com/video/BV1Do3X6PESo");
        item.setCoverSourceUrl("https://cdn.example.com/cover.jpg");
        item.setMetaJson("{}");
        when(channelItemMapper.selectById(501L)).thenReturn(item);
        when(channelItemMapper.updateById(any(TbInspirationChannelItem.class))).thenReturn(1);
        when(extractor.extract(item.getCanonicalUrl())).thenReturn(new OriginalContentExtractor.ExtractionResult(
                item.getCanonicalUrl(),
                item.getCanonicalUrl(),
                item.getCanonicalUrl(),
                "视频标题",
                "",
                "zh-CN",
                "视频摘要",
                "none",
                "",
                0,
                "media-fingerprint",
                item.getCoverSourceUrl(),
                List.of(new HotspotSourceMediaDTO(
                        "video",
                        "https://player.bilibili.com/player.html?bvid=BV1Do3X6PESo",
                        "page_structured_data",
                        "text/html",
                        "视频标题",
                        0L,
                        0L,
                        0,
                        0
                )),
                "jsoup-structured-media",
                "7",
                BigDecimal.ONE,
                "ready",
                LocalDateTime.of(2026, 8, 3, 10, 0)
        ));

        InspirationContentStatusVO result = service().executeFetch(501L, "fingerprint-501", 101L);

        assertThat(result.getContentStatus()).isEqualTo("ready");
        assertThat(item.getContentFormat()).isEqualTo("none");
        assertThat(item.getContentBody()).isEmpty();
        assertThat(item.getContentStorageKey()).isNull();
        assertThat(item.getMediaJson())
                .contains("page_structured_data", "player.bilibili.com")
                .contains("page_cover");
        verify(objectStorageService, never()).uploadDeduplicatedBytes(any(), any(), any(), any(), any(), any());
    }

    @Test
    void hotlistRssJobRunsPageExtractorWhenHotspotContextIsPresent() {
        TbInspirationChannelItem item = new TbInspirationChannelItem();
        item.setId(501L);
        item.setTitle("AP News 标题");
        item.setSummary("Feed 摘要");
        item.setChannelItemKey("source-501");
        item.setContentFingerprint("fingerprint-501");
        item.setCanonicalUrl("https://apnews.com/article/501");
        item.setMetaJson("{}");
        when(channelItemMapper.selectById(501L)).thenReturn(item);
        when(channelItemMapper.updateById(any(TbInspirationChannelItem.class))).thenReturn(1);
        when(extractor.extract(item.getCanonicalUrl())).thenReturn(new OriginalContentExtractor.ExtractionResult(
                item.getCanonicalUrl(),
                item.getCanonicalUrl(),
                item.getCanonicalUrl(),
                item.getTitle(),
                "AP",
                "en",
                item.getSummary(),
                "html",
                "<p>This is the complete AP News article body with enough context for reading.</p>",
                78,
                "page-fingerprint",
                "",
                List.of(),
                "mozilla-readability",
                "worker",
                BigDecimal.ONE,
                "ready",
                LocalDateTime.of(2026, 8, 5, 9, 0)
        ));

        InspirationContentStatusVO result = service().executeFetch(
                501L,
                "fingerprint-501",
                101L,
                201L
        );

        assertThat(result.getContentStatus()).isEqualTo("ready");
        assertThat(result.getContentSource()).isEqualTo("page-readability");
        verify(extractor).extract(item.getCanonicalUrl());
        verify(channelItemMapper, never()).usesFeedContentByItemId(501L);
    }

    @Test
    void historicalRssJobReturnsFeedContentWithoutRunningExtractorOrClearingBody() {
        TbInspirationChannelItem item = new TbInspirationChannelItem();
        item.setId(501L);
        item.setTitle("RSS 文章");
        item.setSummary("RSS 摘要");
        item.setContentFormat("html");
        item.setContentBody("<p>Feed 已提供的正文</p>");
        item.setContentSizeBytes(32L);
        item.setMetaJson("{\"contentEvidence\":{\"status\":\"failed\"}}");
        when(channelItemMapper.selectById(501L)).thenReturn(item);
        when(channelItemMapper.usesFeedContentByItemId(501L)).thenReturn(true);

        InspirationContentStatusVO result = service().executeFetch(501L, "", 101L);

        assertThat(result.getContentStatus()).isEqualTo("ready");
        assertThat(result.getContentSource()).isEqualTo("feed-content");
        assertThat(item.getContentBody()).isEqualTo("<p>Feed 已提供的正文</p>");
        verify(extractor, never()).extract(any());
        verify(channelItemMapper, never()).updateById(any(TbInspirationChannelItem.class));
        verify(objectStorageService, never()).deleteTrustedObject(any());
    }

    private void prepareHotspot(String metaJson, long contentSizeBytes) {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        InspirationSubscriptionDetailRow row = new InspirationSubscriptionDetailRow();
        row.setItemId(501L);
        row.setTitle("摘要");
        row.setSummary("摘要");
        row.setInspirationType("article");
        row.setSourceKind("html");
        row.setCollectMode("html");
        row.setCanonicalUrl("https://example.com/source-501");
        row.setContentSizeBytes(contentSizeBytes);
        row.setMetaJson(metaJson);
        when(channelItemMapper.selectHotspotSourceDetail(101L, 501L)).thenReturn(row);
        TbInspirationChannelItem item = new TbInspirationChannelItem();
        item.setId(501L);
        item.setChannelItemKey("source-501");
        item.setContentFingerprint("fingerprint-501");
        item.setMetaJson(metaJson);
        when(channelItemMapper.selectById(501L)).thenReturn(item);
        when(channelItemMapper.updateById(any(TbInspirationChannelItem.class))).thenReturn(1);
    }

    private OriginalContentFetchService service() {
        return new OriginalContentFetchService(
                channelItemMapper,
                hotspotItemMapper,
                workspaceService,
                extractor,
                new InspirationMediaCodec(),
                objectStorageService,
                jobService
        );
    }

    private WorkspaceRequestContext context() {
        return WorkspaceRequestContext.builder().workspaceId(10L).operatorUserId(20L).build();
    }

    private JobRefDTO job(Long id, String status) {
        return new JobRefDTO(
                id, 10L, null, null, "job-key", "trace", 20L, null, null,
                "inspiration_original_content_fetch", status, "{}", "{}", "", 0, 3, 60,
                false, null, null, null, null, null, null
        );
    }
}
