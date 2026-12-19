package com.pip.studio.module.inspiration.service.subscription;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.model.form.JobCreateForm;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.model.dto.InspirationOpmlPreviewEntry;
import com.pip.studio.module.inspiration.model.dto.InspirationOpmlPreviewSnapshot;
import com.pip.studio.module.inspiration.model.form.InspirationOpmlImportForm;
import com.pip.studio.module.inspiration.model.vo.InspirationOpmlImportVO;
import com.pip.studio.module.inspiration.model.vo.InspirationOpmlPreviewVO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotIdentityService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InspirationOpmlServiceTest {

    @Mock
    private TbInspirationChannelMapper channelMapper;
    @Mock
    private HotspotIdentityService identityService;
    @Mock
    private InspirationOpmlPreviewCacheService cacheService;
    @Mock
    private JobService jobService;
    @Mock
    private WorkspaceService workspaceService;

    private InspirationOpmlService service;

    @BeforeEach
    void setUp() {
        service = new InspirationOpmlService(
                channelMapper,
                identityService,
                cacheService,
                jobService,
                workspaceService,
                new InspirationSubscriptionSourceScopePolicy()
        );
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
    }

    @Test
    void importsStandardOpmlAndNormalizesPublicHubLinks() {
        stubIdentity();
        var preview = service.preview(context(), file("""
                <opml><body><outline xmlUrl="https://example.org/feed.xml"/>
                <outline xmlUrl="rsshub://rss/https%3A%2F%2Fexample.org%2Ffeed.xml"/>
                <outline xmlUrl="https://rsshub.app/github/trending/daily"/>
                <outline xmlUrl="http://localhost/feed"/></body></opml>
                """));
        assertThat(preview.getDuplicateCount()).isOne();
        assertThat(preview.getImportableCount()).isEqualTo(2);
        assertThat(preview.getItems().get(2).getFeedUrl()).isEqualTo("rsshub://github/trending/daily");
        assertThat(preview.getItems().get(3).getStatus()).isEqualTo("invalid");
    }

    @Test
    void previewEnforcesTheCurrentOperationalLimitBeforeSavingAPlan() {
        var config = org.mockito.Mockito.mock(com.pip.studio.module.inspiration.service.ops.InspirationNewsConfigService.class);
        when(config.integer("subscription", "opmlMaxFeeds")).thenReturn(1);
        service.setConfigService(config);
        stubIdentity();
        var file = file("""
                <opml><body>
                  <outline xmlUrl="rsshub://example/a.xml"/>
                  <outline xmlUrl="rsshub://example/b.xml"/>
                </body></opml>
                """);
        assertThatThrownBy(() -> service.preview(context(), file)).hasMessageContaining("最多允许 1");
        org.mockito.Mockito.verifyNoInteractions(cacheService, jobService, channelMapper);
    }

    @Test
    void rejectsMalformedXmlAndDtd() {
        MockMultipartFile malformed = file("<opml><body>");
        MockMultipartFile dtd = file("""
                <?xml version="1.0"?>
                <!DOCTYPE opml [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
                <opml version="2.0"><body><outline text="x" xmlUrl="rsshub://example/feed.xml"/></body></opml>
                """);

        assertThatThrownBy(() -> service.preview(context(), malformed))
                .isInstanceOf(BusinessException.class)
                .extracting(error -> ((BusinessException) error).getCodeInt())
                .isEqualTo(Code.INSPIRATION_OPML_INVALID.getCode());
        assertThatThrownBy(() -> service.preview(context(), dtd))
                .isInstanceOf(BusinessException.class)
                .extracting(error -> ((BusinessException) error).getCodeInt())
                .isEqualTo(Code.INSPIRATION_OPML_INVALID.getCode());
    }

    @Test
    void preservesFoldersAndSeparatesPublicAndPrivateExistingChannels() {
        stubIdentity();
        String publicUrl = "rsshub://example/feed.xml";
        String privateUrl = "rsshub://example/private.xml?access_token=secret";
        String publicHash = hash(publicUrl);
        String privateHash = hash(privateUrl);
        TbInspirationChannel publicChannel = channel(101L, publicHash);
        TbInspirationChannel privateChannel = channel(102L, privateHash);
        when(channelMapper.selectList(any())).thenReturn(
                List.of(),
                List.of(publicChannel),
                List.of(privateChannel)
        );
        MockMultipartFile file = file("""
                <opml version="2.0">
                  <body>
                    <outline text="技术">
                      <outline text="公开源" xmlUrl="rsshub://example/feed.xml" htmlUrl="https://example.com"/>
                      <outline text="重复源" xmlUrl="rsshub://example/feed.xml"/>
                    </outline>
                    <outline text="私有源" xmlUrl="rsshub://example/private.xml?access_token=secret"/>
                  </body>
                </opml>
                """);

        InspirationOpmlPreviewVO result = service.preview(context(), file);

        assertThat(result.getTotalCount()).isEqualTo(3);
        assertThat(result.getDuplicateCount()).isEqualTo(1);
        assertThat(result.getExistingCount()).isEqualTo(2);
        assertThat(result.getImportableCount()).isEqualTo(2);
        assertThat(result.getItems())
                .extracting(item -> item.getFolderPath() + ":" + item.getStatus())
                .containsExactly("技术:existing", "技术:duplicate", ":existing");
        assertThat(result.getItems().get(0).getExistingChannelId()).isEqualTo(101L);
        assertThat(result.getItems().get(2).getExistingChannelId()).isEqualTo(102L);
        verify(channelMapper, times(3)).selectList(any());
        ArgumentCaptor<InspirationOpmlPreviewSnapshot> snapshotCaptor =
                ArgumentCaptor.forClass(InspirationOpmlPreviewSnapshot.class);
        verify(cacheService).save(snapshotCaptor.capture());
        assertThat(snapshotCaptor.getValue().workspaceId()).isEqualTo(10L);
        assertThat(snapshotCaptor.getValue().userId()).isEqualTo(20L);
    }

    @Test
    void previewPrefersSystemAndFindsPublicFeedsAlreadyCreatedInCurrentWorkspace() {
        stubIdentity();
        if (TableInfoHelper.getTableInfo(TbInspirationChannel.class) == null) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), TbInspirationChannel.class);
        }
        String systemHash = hash("rsshub://example/system.xml");
        String workspaceHash = hash("rsshub://example/workspace.xml");
        String privateHash = hash("rsshub://example/private.xml?token=secret");
        when(channelMapper.selectList(any())).thenReturn(
                List.of(),
                List.of(channel(101L, systemHash)),
                List.of(channel(201L, systemHash), channel(202L, workspaceHash), channel(203L, privateHash))
        );

        var result = service.preview(context(), file("""
                <opml><body>
                  <outline xmlUrl="rsshub://example/system.xml"/>
                  <outline xmlUrl="rsshub://example/workspace.xml"/>
                  <outline xmlUrl="rsshub://example/private.xml?token=secret"/>
                </body></opml>
                """));

        assertThat(result.getItems()).extracting(item -> item.getExistingChannelId())
                .containsExactly(101L, 202L, 203L);
        ArgumentCaptor<LambdaQueryWrapper<TbInspirationChannel>> queries =
                ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(channelMapper, times(2)).selectList(queries.capture());
        var system = queries.getAllValues().getFirst();
        assertThat(system.getSqlSegment()).contains("f_workspace_id IS NULL")
                .doesNotContain("f_subscription_enabled", "f_compliance_status", "f_lifecycle_status");
        assertThat(system.getParamNameValuePairs())
                .containsValue(systemHash).containsValue(workspaceHash).doesNotContainValue(privateHash);
        var workspace = queries.getAllValues().getLast();
        assertThat(workspace.getSqlSegment()).contains("f_workspace_id")
                .doesNotContain("f_source_kind", "f_subscription_enabled");
        assertThat(workspace.getParamNameValuePairs())
                .containsValue("workspace").containsValue(10L)
                .containsValue(systemHash).containsValue(workspaceHash).containsValue(privateHash);
    }

    @Test
    void rejectsMoreThanFiveThousandFeeds() {
        stubIdentity();
        StringBuilder xml = new StringBuilder("<opml version=\"2.0\"><body>");
        for (int index = 0; index <= 5_000; index++) {
            xml.append("<outline text=\"")
                    .append(index)
                    .append("\" xmlUrl=\"rsshub://example/")
                    .append(index)
                    .append(".xml\"/>");
        }
        xml.append("</body></opml>");

        assertThatThrownBy(() -> service.preview(context(), file(xml.toString())))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("5000");
    }

    @Test
    void submitsBoundedImportJobFromPreviewSelection() {
        stubSha256();
        InspirationOpmlPreviewSnapshot snapshot = new InspirationOpmlPreviewSnapshot(
                10L,
                20L,
                "previewtoken1234567890",
                List.of(
                        new InspirationOpmlPreviewEntry(
                                "item-1",
                                "技术",
                                "One",
                                "rsshub://example/1.xml",
                                "https://example.com",
                                "ready",
                                null
                        ),
                        new InspirationOpmlPreviewEntry(
                                "item-2",
                                "技术",
                                "Two",
                                "rsshub://example/2.xml",
                                "https://example.com",
                                "duplicate",
                                null
                        )
                )
        );
        when(cacheService.require(10L, 20L, "previewtoken1234567890")).thenReturn(snapshot);
        when(jobService.createJobRef(eq(context()), any(JobCreateForm.class))).thenReturn(
                new JobRefDTO(700L, 10L, null, 20L, null, "{}")
        );
        InspirationOpmlImportForm form = new InspirationOpmlImportForm();
        form.setPreviewToken("previewtoken1234567890");
        form.setInspirationType("article");
        form.setSelectedKeys(List.of("item-1"));

        InspirationOpmlImportVO result = service.submitImport(context(), form);

        assertThat(result.getJobId()).isEqualTo(700L);
        assertThat(result.getWorkspaceId()).isEqualTo(10L);
        assertThat(result.getSelectedCount()).isEqualTo(1);
        verify(cacheService).retainForImport(snapshot);
        ArgumentCaptor<JobCreateForm> jobCaptor = ArgumentCaptor.forClass(JobCreateForm.class);
        verify(jobService).createJobRef(eq(context()), jobCaptor.capture());
        JobCreateForm request = jobCaptor.getValue();
        assertThat(request.getJobType()).isEqualTo("inspiration_opml_import");
        assertThat(request.getTimeoutSeconds()).isEqualTo(1800);
        assertThat(request.getMaxAttempts()).isEqualTo(1);
        assertThat(request.getInputJson())
                .contains("\"workspace_id\":10")
                .contains("\"user_id\":20")
                .contains("\"selected_keys\":[\"item-1\"]");
    }

    private TbInspirationChannel channel(Long id, String hash) {
        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setId(id);
        channel.setSourceUrlHash(hash);
        return channel;
    }

    private MockMultipartFile file(String xml) {
        return new MockMultipartFile(
                "file",
                "subscriptions.opml",
                "text/xml",
                xml.getBytes(StandardCharsets.UTF_8)
        );
    }

    private String hash(String value) {
        return String.format("%064x", Math.abs(value.hashCode()));
    }

    private void stubIdentity() {
        when(identityService.canonicalSourceUrl(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
        stubSha256();
    }

    private void stubSha256() {
        when(identityService.sha256(anyString())).thenAnswer(invocation -> {
            String input = invocation.getArgument(0);
            return String.format("%064x", Math.abs(input.hashCode()));
        });
    }

    private WorkspaceRequestContext context() {
        return WorkspaceRequestContext.builder()
                .workspaceId(10L)
                .operatorUserId(20L)
                .requestSource("test")
                .traceId("trace-opml")
                .build();
    }
}
