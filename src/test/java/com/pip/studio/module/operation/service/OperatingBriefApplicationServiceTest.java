package com.pip.studio.module.operation.service;

import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.account.service.PlatformAccountService;
import com.pip.studio.module.content.model.dto.OperatingBriefContentSummaryDTO;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.operation.entity.TbOperatingBriefSnapshot;
import com.pip.studio.module.operation.mapper.TbOperatingBriefSnapshotMapper;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.entity.TbWorkspaceMember;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OperatingBriefApplicationServiceTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Mock
    private TbOperatingBriefSnapshotMapper operatingBriefSnapshotMapper;

    @Mock
    private ContentService contentService;

    @Mock
    private WorkspaceService workspaceApplicationService;

    @Mock
    private PlatformAccountService platformAccountService;

    @BeforeAll
    static void initMybatisPlusTableInfo() {
        initTableInfo(TbOperatingBriefSnapshot.class);
    }

    @Test
    void createsSnapshotFromPlatformAccountConfigAndBuildsPromptText() {
        WorkspaceRequestContext context = context();
        PlatformAccountShellDTO account = platformAccount();
        OperatingBriefContentSummaryDTO recentArticle = recentArticle();

        when(platformAccountService.shellForContext(context, account.getId())).thenReturn(account);
        when(contentService.listOperatingBriefRecentContent(context.getWorkspaceId(), account.getId(), 5)).thenReturn(List.of(recentArticle));
        when(operatingBriefSnapshotMapper.insert(any(TbOperatingBriefSnapshot.class))).thenAnswer(invocation -> {
            TbOperatingBriefSnapshot snapshot = invocation.getArgument(0);
            snapshot.setId(300L);
            return 1;
        });

        TbOperatingBriefSnapshot snapshot = service().createSnapshotForContext(context, "article.generate:500");

        ArgumentCaptor<TbOperatingBriefSnapshot> snapshotCaptor = ArgumentCaptor.forClass(TbOperatingBriefSnapshot.class);
        verify(operatingBriefSnapshotMapper).insert(snapshotCaptor.capture());
        TbOperatingBriefSnapshot inserted = snapshotCaptor.getValue();
        JsonNode briefJson = json(inserted.getBriefJson());

        assertThat(snapshot).isSameAs(inserted);
        assertThat(inserted.getId()).isEqualTo(300L);
        assertThat(inserted.getWorkspaceId()).isEqualTo(context.getWorkspaceId());
        assertThat(inserted.getPlatformAccountId()).isEqualTo(account.getId());
        assertThat(inserted.getSourceType()).isEqualTo(OperatingBriefService.SOURCE_TYPE_PLATFORM_ACCOUNT);
        assertThat(inserted.getSourceRefId()).isEqualTo(account.getId());
        assertThat(inserted.getAccountName()).isEqualTo(account.getName());
        assertThat(inserted.getSnapshotReason()).isEqualTo("article.generate:500");
        assertThat(inserted.getStatus()).isEqualTo("active");
        assertThat(inserted.getSourceHash()).hasSize(64);
        assertThat(inserted.getCreateUserId()).isEqualTo(context.getOperatorUserId());
        assertThat(inserted.getUpdateUserId()).isEqualTo(context.getOperatorUserId());

        assertThat(briefJson.get("accountName").asText()).isEqualTo("增长研究所");
        assertThat(textArray(briefJson.get("topics"))).containsExactly("AI", "增长");
        assertThat(briefJson.get("audience").asText()).isEqualTo("创业者和运营负责人");
        assertThat(briefJson.get("writingPersona").asText()).isEqualTo("冷静的增长顾问");
        assertThat(briefJson.get("styleProfile").asText()).isEqualTo("案例先行，结论明确");
        assertThat(briefJson.get("tone").asText()).isEqualTo("克制、直接");
        assertThat(briefJson.get("stickerDefaults").get("imageCount").asInt()).isEqualTo(4);
        assertThat(briefJson.get("stickerDefaults").get("ratio").asText()).isEqualTo("1280:1707");
        assertThat(briefJson.get("stickerDefaults").get("captionWords").asInt()).isEqualTo(160);
        assertThat(briefJson.get("recentContent").get(0).get("title").asText()).isEqualTo("上周复盘");
        assertThat(briefJson.get("recentHotspotPreference").get("recentHotspots")).isEmpty();

        String promptText = service().briefPromptText(inserted, 2000);
        assertThat(promptText)
                .contains("OperatingBriefSnapshotId：300")
                .contains("账号名：增长研究所")
                .contains("主题方向：[\"AI\",\"增长\"]")
                .contains("目标读者：创业者和运营负责人")
                .contains("贴图默认配置：")
                .contains("最近内容摘要：")
                .contains("最近热点偏好：");
    }

    @Test
    void createsSnapshotFromActiveChannelAccountContext() {
        WorkspaceRequestContext context = WorkspaceRequestContext.builder()
                .workspaceId(100L)
                .operatorUserId(9L)
                .activePlatformAccountId(200L)
                .requestSource("web")
                .traceId("trace-context")
                .build();
        PlatformAccountShellDTO account = platformAccount();
        OperatingBriefContentSummaryDTO recentArticle = recentArticle();

        when(platformAccountService.shellForContext(context, account.getId())).thenReturn(account);
        when(contentService.listOperatingBriefRecentContent(context.getWorkspaceId(), account.getId(), 5)).thenReturn(List.of(recentArticle));
        when(operatingBriefSnapshotMapper.insert(any(TbOperatingBriefSnapshot.class))).thenAnswer(invocation -> {
            TbOperatingBriefSnapshot snapshot = invocation.getArgument(0);
            snapshot.setId(301L);
            return 1;
        });

        TbOperatingBriefSnapshot snapshot = service().createSnapshotForContext(context, "command:content.generate_article");

        ArgumentCaptor<TbOperatingBriefSnapshot> snapshotCaptor = ArgumentCaptor.forClass(TbOperatingBriefSnapshot.class);
        verify(operatingBriefSnapshotMapper).insert(snapshotCaptor.capture());
        TbOperatingBriefSnapshot inserted = snapshotCaptor.getValue();
        JsonNode briefJson = json(inserted.getBriefJson());

        assertThat(snapshot).isSameAs(inserted);
        assertThat(inserted.getId()).isEqualTo(301L);
        assertThat(inserted.getWorkspaceId()).isEqualTo(context.getWorkspaceId());
        assertThat(inserted.getPlatformAccountId()).isEqualTo(context.getActivePlatformAccountId());
        assertThat(inserted.getSourceRefId()).isEqualTo(account.getId());
        assertThat(inserted.getSnapshotReason()).isEqualTo("command:content.generate_article");
        assertThat(inserted.getTraceId()).isEqualTo("trace-context");
        assertThat(inserted.getCreateUserId()).isEqualTo(context.getOperatorUserId());
        assertThat(briefJson.get("platformKey").asText()).isEqualTo(PlatformAccountService.PLATFORM_WECHAT_MP);
        assertThat(briefJson.get("recentContent").get(0).get("contentItemId").asLong()).isEqualTo(recentArticle.contentItemId());
    }

    @Test
    void normalizesTopicAndHotspotTagArraysWithJacksonBoundary() {
        WorkspaceRequestContext context = context();
        PlatformAccountShellDTO account = PlatformAccountShellDTO.builder()
                .id(200L)
                .platformKey(PlatformAccountService.PLATFORM_WECHAT_MP)
                .platformLabel("微信公众号")
                .name("增长研究所")
                .topics(List.of("AI", "增长", "", "7"))
                .audience("创业者和运营负责人")
                .writingPersona("冷静的增长顾问")
                .styleProfile("案例先行，结论明确")
                .tone("克制、直接")
                .active(true)
                .build();
        when(platformAccountService.shellForContext(context, account.getId())).thenReturn(account);
        when(contentService.listOperatingBriefRecentContent(context.getWorkspaceId(), account.getId(), 5)).thenReturn(List.of());
        when(operatingBriefSnapshotMapper.insert(any(TbOperatingBriefSnapshot.class))).thenAnswer(invocation -> {
            TbOperatingBriefSnapshot snapshot = invocation.getArgument(0);
            snapshot.setId(302L);
            return 1;
        });

        TbOperatingBriefSnapshot snapshot = service().createSnapshotForContext(context, "topic-normalize");
        JsonNode briefJson = json(snapshot.getBriefJson());

        assertThat(textArray(briefJson.get("topics"))).containsExactly("AI", "增长", "7");
        assertThat(textArray(briefJson.get("recentHotspotPreference").get("topics")))
                .containsExactly("AI", "增长", "7");
        assertThat(briefJson.get("recentHotspotPreference").get("recentHotspots")).isEmpty();
    }

    @Test
    void getSnapshotRejectsNonWorkspaceMemberBeforeReadingBriefFacts() {
        when(workspaceApplicationService.isActiveMember(100L, 88L)).thenReturn(false);

        assertThatThrownBy(() -> service().getSnapshot(100L, 300L, 88L))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.ACCESS_DENIED.getCode());

        verify(operatingBriefSnapshotMapper, never()).selectOne(any());
    }

    @Test
    void getSnapshotReturnsWorkspaceScopedSnapshotForActiveMember() {
        TbWorkspaceMember member = new TbWorkspaceMember();
        member.setWorkspaceId(100L);
        member.setUserId(9L);
        member.setStatus(WorkspaceService.STATUS_ACTIVE);
        TbOperatingBriefSnapshot stored = new TbOperatingBriefSnapshot();
        stored.setId(300L);
        stored.setWorkspaceId(100L);

        when(workspaceApplicationService.isActiveMember(100L, 9L)).thenReturn(true);
        when(operatingBriefSnapshotMapper.selectOne(any())).thenReturn(stored);

        TbOperatingBriefSnapshot snapshot = service().getSnapshot(100L, 300L, 9L);

        assertThat(snapshot).isSameAs(stored);
        verify(operatingBriefSnapshotMapper).selectOne(any());
    }

    private OperatingBriefService service() {
        return new OperatingBriefService(
                operatingBriefSnapshotMapper,
                contentService,
                workspaceApplicationService,
                platformAccountService
        );
    }

    private JsonNode json(String value) {
        try {
            return OBJECT_MAPPER.readTree(value);
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid JSON", ex);
        }
    }

    private List<String> textArray(JsonNode array) {
        List<String> result = new ArrayList<>();
        if (array == null || !array.isArray()) {
            return result;
        }
        array.forEach(item -> result.add(item.asText()));
        return result;
    }

    private static void initTableInfo(Class<?> entityType) {
        if (TableInfoHelper.getTableInfo(entityType) == null) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), entityType);
        }
    }

    private WorkspaceRequestContext context() {
        return WorkspaceRequestContext.builder()
                .workspaceId(100L)
                .operatorUserId(9L)
                .activePlatformAccountId(200L)
                .requestSource("web")
                .traceId("trace-platform-account")
                .build();
    }

    private PlatformAccountShellDTO platformAccount() {
        return PlatformAccountShellDTO.builder()
                .id(200L)
                .platformKey(PlatformAccountService.PLATFORM_WECHAT_MP)
                .platformLabel("微信公众号")
                .name("增长研究所")
                .topics(List.of("AI", "增长"))
                .audience("创业者和运营负责人")
                .writingPersona("冷静的增长顾问")
                .styleProfile("案例先行，结论明确")
                .tone("克制、直接")
                .stickerDefaultImageCount(4)
                .stickerDefaultRatio("1280:1707")
                .stickerDefaultCaptionWords(160)
                .stickerNotes("每张图只表达一个核心结论")
                .active(true)
                .build();
    }

    private OperatingBriefContentSummaryDTO recentArticle() {
        return new OperatingBriefContentSummaryDTO(
                700L,
                "article",
                "上周复盘",
                "复盘上周 AI 产品增长线索。",
                "published"
        );
    }

}
