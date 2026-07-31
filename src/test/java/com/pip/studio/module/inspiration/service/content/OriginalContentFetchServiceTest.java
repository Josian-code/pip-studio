package com.pip.studio.module.inspiration.service.content;

import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.model.form.JobCreateForm;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.inspiration.entity.TbInspirationChannelItem;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelItemMapper;
import com.pip.studio.module.inspiration.model.dto.InspirationSubscriptionDetailRow;
import com.pip.studio.module.inspiration.model.vo.InspirationContentFetchVO;
import com.pip.studio.module.material.service.ObjectStorageService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OriginalContentFetchServiceTest {

    @Mock private TbInspirationChannelItemMapper channelItemMapper;
    @Mock private WorkspaceService workspaceService;
    @Mock private OriginalContentExtractor extractor;
    @Mock private ObjectStorageService objectStorageService;
    @Mock private JobService jobService;

    @Test
    void activeJobIsReusedAcrossRepeatedSubmissions() {
        prepare("{\"contentEvidence\":{\"status\":\"fetching\",\"jobId\":100}}", 0L);
        when(jobService.findJobRef(100L)).thenReturn(job(100L, "queued"));

        InspirationContentFetchVO result = service().submit(context(), 501L);

        assertThat(result.getJobId()).isEqualTo(100L);
        assertThat(result.getReusedJob()).isTrue();
        verify(jobService).lockJobCreation("inspiration-content-fetch", "10:501");
        verify(jobService, never()).createJobRef(any(), any());
    }

    @Test
    void terminalJobCreatesANewRetryJobInsteadOfReturningADeadQueueEntry() {
        prepare("{\"contentEvidence\":{\"status\":\"failed\",\"jobId\":100}}", 0L);
        when(jobService.findJobRef(100L)).thenReturn(job(100L, "failed"));
        when(jobService.createJobRef(any(), any())).thenReturn(job(101L, "queued"));

        InspirationContentFetchVO result = service().submit(context(), 501L);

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
        row.setSummary("摘要");
        row.setContentSizeBytes(128L);
        row.setMetaJson("{}");
        when(channelItemMapper.selectReadableSubscriptionDetail(10L, 20L, 501L)).thenReturn(row);

        InspirationContentFetchVO result = service().submit(context(), 501L);

        assertThat(result.getContentStatus()).isEqualTo("ready");
        assertThat(result.getExistingContent()).isTrue();
        verify(jobService, never()).createJobRef(any(), any());
    }

    @Test
    void hotspotSourceSubmissionUsesHotspotAssociationInsteadOfSubscriptionFollow() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        InspirationSubscriptionDetailRow row = new InspirationSubscriptionDetailRow();
        row.setItemId(501L);
        row.setTitle("公众号文章");
        row.setSummary("10.0万");
        row.setInspirationType("article");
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
    void hotspotSourceReusesMeaningfulSummaryDespiteOldFailureStatus() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        InspirationSubscriptionDetailRow row = new InspirationSubscriptionDetailRow();
        row.setItemId(501L);
        row.setTitle("知乎问题");
        row.setSummary("这是知乎热榜已经提供的完整问题背景和说明。");
        row.setInspirationType("article");
        row.setCanonicalUrl("https://www.zhihu.com/question/501");
        row.setContentSizeBytes(0L);
        row.setMetaJson("{\"contentEvidence\":{\"status\":\"failed\"}}");
        when(channelItemMapper.selectHotspotSourceDetail(101L, 501L)).thenReturn(row);

        InspirationContentFetchVO result = service().submitHotspotSource(context(), 101L, 501L);

        assertThat(result.getContentStatus()).isEqualTo("ready");
        assertThat(result.getExistingContent()).isTrue();
        verify(jobService, never()).createJobRef(any(), any());
    }

    private void prepare(String metaJson, long contentSizeBytes) {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        InspirationSubscriptionDetailRow row = new InspirationSubscriptionDetailRow();
        row.setItemId(501L);
        row.setTitle("摘要");
        row.setSummary("摘要");
        row.setContentSizeBytes(contentSizeBytes);
        row.setMetaJson(metaJson);
        when(channelItemMapper.selectReadableSubscriptionDetail(10L, 20L, 501L)).thenReturn(row);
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
