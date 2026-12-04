package com.pip.studio.module.inspiration.service.subscription;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.external.hotspot.HotspotFetchEvidenceException;
import com.pip.studio.module.external.hotspot.HotspotUpstreamRateLimitException;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchChannelDTO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotSourceFetchService;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchResult;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchedItem;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.model.form.InspirationTemplateSubscriptionForm;
import com.pip.studio.module.inspiration.model.vo.InspirationFollowVO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotIdentityService;
import com.pip.studio.module.inspiration.service.ops.HotspotSubscriptionProviderProperties;
import com.pip.studio.module.inspiration.support.HotspotTestFixtures;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InspirationTemplateSubscriptionServiceTest {

    @Mock
    private TbInspirationChannelMapper channelMapper;
    @Mock
    private HotspotSourceFetchService fetchService;
    @Mock
    private HotspotIdentityService identityService;
    @Mock
    private InspirationCustomSubscriptionPersistenceService persistenceService;
    @Mock
    private WorkspaceService workspaceService;

    @Test
    void rendersValidatesAndPersistsSharedTemplateInstance() {
        InspirationTemplateSubscriptionService service = new InspirationTemplateSubscriptionService(
                channelMapper,
                fetchService,
                identityService,
                persistenceService,
                workspaceService,
                new HotspotSubscriptionProviderProperties()
        );
        WorkspaceRequestContext context = WorkspaceRequestContext.builder()
                .workspaceId(10L)
                .operatorUserId(20L)
                .build();
        InspirationTemplateSubscriptionForm form = new InspirationTemplateSubscriptionForm();
        form.setTemplateChannelId(3202L);
        form.setInspirationType("article");
        form.setParameters(Map.of("repo", "openai-python", "owner", "openai"));
        TbInspirationChannel template = template();
        InspirationFollowVO expected = InspirationFollowVO.builder().followId(100L).build();
        String feedUrl = "https://github.com/openai/openai-python/releases.atom";
        String parametersJson = "{\"owner\":\"openai\",\"repo\":\"openai-python\"}";
        String parameterHash = "a".repeat(64);

        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        when(channelMapper.selectById(3202L)).thenReturn(template);
        when(identityService.canonicalSourceUrl(feedUrl)).thenReturn(feedUrl);
        when(fetchService.previewResult(any(), any(), eq(30))).thenReturn(
                new HotspotFetchResult(
                        "template-rss-validation-3202",
                        "GitHub Releases",
                        "",
                        List.of(HotspotTestFixtures.sourceItem(
                                "release",
                                "Release",
                                "https://github.com/openai/openai-python/releases/tag/v1",
                                "",
                                0,
                                "",
                                "",
                                false,
                                "",
                                0,
                                "",
                                "{}",
                                "",
                                "",
                                ""
                        )),
                        false,
                        false,
                        "",
                        "",
                        "",
                        "",
                        "{\"finalRequestUrl\":\"" + feedUrl + "\"}"
                )
        );
        when(identityService.sha256(parametersJson)).thenReturn(parameterHash);
        when(persistenceService.createOrReuseTemplateInstance(
                context,
                template,
                feedUrl,
                "openai/openai-python · GitHub Releases",
                "article",
                "https://github.com/",
                parameterHash,
                parametersJson,
                form,
                com.fasterxml.jackson.databind.node.MissingNode.getInstance()
        )).thenReturn(expected);

        InspirationFollowVO actual = service.createSubscription(context, form);

        ArgumentCaptor<HotspotFetchChannelDTO> channelCaptor =
                ArgumentCaptor.forClass(HotspotFetchChannelDTO.class);
        verify(fetchService).previewResult(any(), channelCaptor.capture(), eq(30));
        assertThat(channelCaptor.getValue().rawConfigJson())
                .contains("\"feedUrl\":\"" + feedUrl + "\"")
                .contains("\"sourceName\":\"openai/openai-python · GitHub Releases\"");
        assertThat(actual).isSameAs(expected);
    }

    private TbInspirationChannel template() {
        TbInspirationChannel template = new TbInspirationChannel();
        template.setId(3202L);
        template.setSourceScope("system");
        template.setPlatformId(2005L);
        template.setChannelKey("github-releases-rss-template");
        template.setChannelName("仓库版本模板");
        template.setSourceKind("rss");
        template.setHotlistEnabled(false);
        template.setSubscriptionEnabled(true);
        template.setEntryType("route_template");
        template.setSubscriptionCatalogVisible(true);
        template.setFollowable(false);
        template.setCollectPolicy("manual");
        template.setCollectMode("rss");
        template.setAdapterCode("generic_rss");
        template.setTemplateVersion("v1");
        template.setTemplateSchemaJson("""
                {"type":"object","required":["owner","repo"],"properties":{
                  "owner":{"type":"string","minLength":1,"title":"仓库所有者"},
                  "repo":{"type":"string","minLength":1,"title":"仓库名"}
                }}
                """);
        template.setConfigStatus("ready");
        template.setConfigJson("""
                {"feedUrlTemplate":"https://github.com/:owner/:repo/releases.atom",
                 "providerType":"direct",
                 "sourceName":"GitHub Releases","requiresInstantiation":true}
                """);
        template.setHomeUrl("https://github.com/");
        template.setLifecycleStatus("paused");
        template.setComplianceStatus("allowed");
        template.setManualRequired(false);
        return template;
    }

    @Test
    void previewsAndSavesAnEmptyFxTwitterArticleListWithTheSameParameters() {
        var service = service(new HotspotSubscriptionProviderProperties());
        var template = template();
        template.setConfigJson("""
                {"providerType":"fxtwitter","feedUrlTemplate":"https://api.fxtwitter.com/2/profile/{handle}/articles",
                 "fxTwitterFeed":"articles","sourceName":"账号长文"}
                """);
        template.setTemplateSchemaJson("""
                {"type":"object","required":["handle"],"properties":{
                "handle":{"pattern":"[A-Za-z0-9_]{1,15}"},"count":{"default":"20","transport":"query","pattern":"[1-9][0-9]?|100"},
                "lang":{"transport":"query"}}}
                """);
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        when(channelMapper.selectById(3202L)).thenReturn(template);
        when(identityService.canonicalSourceUrl(any())).thenAnswer(call -> call.getArgument(0));
        when(fetchService.previewResult(any(), any(), eq(30))).thenReturn(new HotspotFetchResult(
                "fx", "账号长文", "", List.of(), false, false, "", "", "", "", "{\"feedParsed\":true}"));
        var form = form(3202L, "article", Map.of("handle", "NASA"));
        String url = "https://api.fxtwitter.com/2/profile/NASA/articles?count=20";
        var preview = service.preview(context(), form);
        assertThat(preview.getNormalizedUrl()).isEqualTo(url);
        assertThat(preview.getStatus()).isEqualTo("feed_ready");
        assertThat(preview.getSampleCount()).isZero();
        String parameters = "{\"count\":\"20\",\"handle\":\"NASA\"}";
        when(identityService.sha256(parameters)).thenReturn("hash");
        service.createSubscription(context(), form);
        verify(persistenceService).createOrReuseTemplateInstance(any(), eq(template), eq(url), eq("NASA · 账号长文"),
                eq("article"), any(), eq("hash"), eq(parameters), eq(form), any());
        var channel = ArgumentCaptor.forClass(HotspotFetchChannelDTO.class);
        verify(fetchService, org.mockito.Mockito.times(2)).previewResult(any(), channel.capture(), eq(30));
        assertThat(channel.getValue().rawConfigJson()).contains("\"fxTwitterFeed\":\"articles\"", "RSS reader", url);
        assertThatThrownBy(() -> service.preview(context(), form(3202L, "article", Map.of("handle", "n/a"))))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.preview(context(), form(3202L, "article", Map.of("handle", "NASA", "count", "101"))))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void canFollowAPlainUsernameWhenPreviewIsTemporarilyUnavailable() {
        var properties = new HotspotSubscriptionProviderProperties();
        var service = service(properties);
        var template = template();
        template.setConfigJson("""
                {"providerType":"rsshub","routeTemplate":"/twitter/user/:id"}
                """);
        template.setTemplateSchemaJson("""
                {"type":"object","required":["id"],"properties":{"id":{"type":"string"}}}
                """);
        var form = form(3202L, "social", Map.of("id", "example"));
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        when(channelMapper.selectById(3202L)).thenReturn(template);
        when(identityService.canonicalSourceUrl(any())).thenAnswer(call -> call.getArgument(0));
        when(fetchService.previewResult(any(), any(), eq(30)))
                .thenThrow(new HotspotFetchEvidenceException(new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED), null, 503))
                .thenThrow(new HotspotUpstreamRateLimitException(429, 30, ""));

        assertThat(service.preview(context(), form).getStatus()).isEqualTo("feed_pending");
        assertThat(service.preview(context(), form).getSamples()).isEmpty();
        when(identityService.sha256(any())).thenReturn("hash");
        var expected = InspirationFollowVO.builder().followId(123L).build();
        when(persistenceService.createOrReuseTemplateInstance(any(), eq(template), eq("rsshub://twitter/user/example"),
                any(), eq("social"), any(), eq("hash"), any(), eq(form), any())).thenReturn(expected);
        assertThat(service.createSubscription(context(), form)).isSameAs(expected);
        verify(fetchService, org.mockito.Mockito.times(2)).previewResult(any(), any(), eq(30));
    }

    @Test
    void rejectsTemplateMarkedForMaintenanceBeforeFetching() {
        InspirationTemplateSubscriptionService service = service(new HotspotSubscriptionProviderProperties());
        TbInspirationChannel template = template();
        template.setManualRequired(true);
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        when(channelMapper.selectById(3202L)).thenReturn(template);

        assertThatThrownBy(() -> service.createSubscription(
                context(),
                form(3202L, "article", Map.of("owner", "openai", "repo", "openai-java"))
        ))
                .isInstanceOf(com.pip.studio.common.exception.BusinessException.class)
                .hasMessage("该订阅渠道正在维护中，暂时无法订阅");

        verify(fetchService, never()).previewResult(any(), any(), any(Integer.class));
    }

    @Test
    void usesConfiguredRsshubBaseUrlAndOmitsEmptyOptionalParameters() {
        HotspotSubscriptionProviderProperties properties = new HotspotSubscriptionProviderProperties();
        properties.setRsshubBaseUrl("https://rsshub.example.com/");
        InspirationTemplateSubscriptionService service = new InspirationTemplateSubscriptionService(
                channelMapper,
                fetchService,
                identityService,
                persistenceService,
                workspaceService,
                properties
        );
        WorkspaceRequestContext context = WorkspaceRequestContext.builder()
                .workspaceId(10L)
                .operatorUserId(20L)
                .build();
        InspirationTemplateSubscriptionForm form = new InspirationTemplateSubscriptionForm();
        form.setTemplateChannelId(3203L);
        form.setInspirationType("video");
        form.setParameters(Map.of("uid", "123456"));
        TbInspirationChannel template = template();
        template.setId(3203L);
        template.setChannelName("用户动态");
        template.setTemplateSchemaJson("""
                {"type":"object","required":["uid"],"properties":{
                  "uid":{"type":"string","minLength":1},
                  "type":{"type":"string","minLength":1}
                }}
                """);
        template.setConfigJson("""
                {"routeTemplate":"/bilibili/user/dynamic/:uid/:type?",
                 "providerType":"rsshub","sourceName":"Bilibili 用户动态"}
                """);
        String feedUrl = "rsshub://bilibili/user/dynamic/123456";
        String parametersJson = """
                {"providerType":"rsshub","uid":"123456"}\
                """;
        String parameterHash = "b".repeat(64);
        InspirationFollowVO expected = InspirationFollowVO.builder().followId(101L).build();

        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        when(channelMapper.selectById(3203L)).thenReturn(template);
        when(identityService.canonicalSourceUrl("https://rsshub.example.com/"))
                .thenReturn("https://rsshub.example.com/");
        when(identityService.canonicalSourceUrl(feedUrl)).thenReturn(feedUrl);
        when(fetchService.previewResult(any(), any(), eq(30))).thenReturn(
                new HotspotFetchResult(
                        "template-rss-validation-3203",
                        "Bilibili 用户动态",
                        "",
                        List.of(HotspotTestFixtures.sourceItem(
                                "dynamic",
                                "动态",
                                "https://www.bilibili.com/opus/1",
                                "",
                                0,
                                "",
                                "",
                                false,
                                "",
                                0,
                                "",
                                "{}",
                                "",
                                "",
                                ""
                        )),
                        false,
                        false,
                        "",
                        "",
                        "",
                        "",
                        "{\"finalRequestUrl\":\"" + feedUrl + "\"}"
                )
        );
        when(identityService.sha256(parametersJson)).thenReturn(parameterHash);
        when(persistenceService.createOrReuseTemplateInstance(
                context,
                template,
                feedUrl,
                "123456 · Bilibili 用户动态",
                "video",
                "https://github.com/",
                parameterHash,
                parametersJson,
                form,
                com.fasterxml.jackson.databind.node.MissingNode.getInstance()
        )).thenReturn(expected);

        InspirationFollowVO actual = service.createSubscription(context, form);

        ArgumentCaptor<HotspotFetchChannelDTO> channelCaptor =
                ArgumentCaptor.forClass(HotspotFetchChannelDTO.class);
        verify(fetchService).previewResult(any(), channelCaptor.capture(), eq(30));
        assertThat(channelCaptor.getValue().rawConfigJson()).contains("\"route\":\"/bilibili/user/dynamic/123456\"")
                .doesNotContain("feedUrl", "providerBaseUrl");
        assertThat(actual).isSameAs(expected);
    }

    @Test
    void rejectsLaterOptionalRouteParameterWhenPreviousSegmentIsEmpty() {
        HotspotSubscriptionProviderProperties properties = new HotspotSubscriptionProviderProperties();
        properties.setRsshubBaseUrl("https://rsshub.example.com/");
        InspirationTemplateSubscriptionService service = new InspirationTemplateSubscriptionService(
                channelMapper,
                fetchService,
                identityService,
                persistenceService,
                workspaceService,
                properties
        );
        WorkspaceRequestContext context = WorkspaceRequestContext.builder()
                .workspaceId(10L)
                .operatorUserId(20L)
                .build();
        InspirationTemplateSubscriptionForm form = new InspirationTemplateSubscriptionForm();
        form.setTemplateChannelId(3204L);
        form.setInspirationType("article");
        form.setParameters(Map.of("day", "2026-07-18"));
        TbInspirationChannel template = template();
        template.setId(3204L);
        template.setChannelName("榜单历史");
        template.setTemplateSchemaJson("""
                {"type":"object","properties":{
                  "rid":{"type":"string","minLength":0},
                  "day":{"type":"string","minLength":0}
                }}
                """);
        template.setConfigJson("""
                {"routeTemplate":"/ranking/:rid?/:day?",
                 "providerType":"rsshub","sourceName":"榜单历史"}
                """);

        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        when(channelMapper.selectById(3204L)).thenReturn(template);

        assertThatThrownBy(() -> service.createSubscription(context, form))
                .isInstanceOf(com.pip.studio.common.exception.BusinessException.class);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void rendersXTimelineWithOnlyNonDefaultRouteParameters(boolean customOptions) {
        HotspotSubscriptionProviderProperties properties = new HotspotSubscriptionProviderProperties();
        properties.setRsshubBaseUrl("https://rsshub.example.com/");
        InspirationTemplateSubscriptionService service = new InspirationTemplateSubscriptionService(
                channelMapper,
                fetchService,
                identityService,
                persistenceService,
                workspaceService,
                properties
        );
        WorkspaceRequestContext context = WorkspaceRequestContext.builder()
                .workspaceId(10L)
                .operatorUserId(20L)
                .build();
        InspirationTemplateSubscriptionForm form = new InspirationTemplateSubscriptionForm();
        form.setTemplateChannelId(3205L);
        form.setInspirationType("social");
        form.setParameters(customOptions ? Map.of(
                "id", "durov",
                "readable", "1",
                "includeReplies", "true"
        ) : Map.of("id", "durov"));
        TbInspirationChannel template = template();
        template.setId(3205L);
        template.setChannelName("Twitter 用户");
        template.setTemplateSchemaJson("""
                {"type":"object","required":["id"],"properties":{
                  "id":{"type":"string","minLength":1,"transport":"path"},
                  "readable":{"type":"string","default":"false","minLength":0,"transport":"routeParams"},
                  "includeReplies":{"type":"string","minLength":0,"transport":"routeParams"}
                },"routeParameterKeys":["readable","includeReplies"],
                  "routeParameterRequired":false}
                """);
        template.setConfigJson("""
                {"routeTemplate":"/twitter/user/:id/:routeParams?",
                 "providerType":"rsshub","sourceName":"Twitter 用户"}
                """);
        String route = "/twitter/user/durov" + (customOptions ? "/readable=1&includeReplies=true" : "");
        String feedUrl = "rsshub:/" + route;
        InspirationFollowVO expected = InspirationFollowVO.builder().followId(102L).build();

        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        when(channelMapper.selectById(3205L)).thenReturn(template);
        if (customOptions) {
            when(identityService.canonicalSourceUrl("https://rsshub.example.com/"))
                    .thenReturn("https://rsshub.example.com/");
        }
        when(identityService.canonicalSourceUrl(feedUrl)).thenReturn(feedUrl);
        when(fetchService.previewResult(any(), any(), eq(30))).thenReturn(
                new HotspotFetchResult(
                        "template-rss-validation-3205",
                        "Twitter 用户",
                        "",
                        List.of(HotspotTestFixtures.sourceItem(
                                "tweet",
                                "Tweet",
                                "https://x.com/durov/status/1",
                                "",
                                0,
                                "",
                                "",
                                false,
                                "",
                                0,
                                "",
                                "{}",
                                "",
                                "",
                                ""
                        )),
                        false,
                        false,
                        "",
                        "",
                        "",
                        "",
                        "{\"feedMetadata\":{\"title\":\"Twitter\"},\"finalRequestUrl\":\"" + feedUrl + "\"}"
                )
        );
        when(identityService.sha256(any())).thenReturn("c".repeat(64));
        when(persistenceService.createOrReuseTemplateInstance(
                eq(context),
                eq(template),
                eq(feedUrl),
                eq("durov · Twitter 用户"),
                eq("social"),
                any(),
                eq("c".repeat(64)),
                any(),
                any(),
                any()
        )).thenReturn(expected);

        if (!customOptions) assertThat(service.preview(context, form).getSuggestedName()).isEqualTo("durov · Twitter 用户");
        InspirationFollowVO actual = service.createSubscription(context, form);

        ArgumentCaptor<HotspotFetchChannelDTO> channelCaptor =
                ArgumentCaptor.forClass(HotspotFetchChannelDTO.class);
        verify(fetchService).previewResult(any(), channelCaptor.capture(), eq(30));
        assertThat(channelCaptor.getValue().rawConfigJson())
                .contains("\"route\":\"" + route + "\"");
        assertThat(actual).isSameAs(expected);
    }

    @Test
    void rendersRepairedRssBridgeTemplateWithRuntimeRsshubProvider() {
        HotspotSubscriptionProviderProperties properties = new HotspotSubscriptionProviderProperties();
        properties.setRsshubBaseUrl("https://rsshub.example.com/");
        InspirationTemplateSubscriptionService service = service(properties);
        WorkspaceRequestContext context = context();
        InspirationTemplateSubscriptionForm form = form(3206L, "article", Map.of());
        TbInspirationChannel template = template();
        template.setId(3206L);
        template.setEntryType("bridge_template");
        template.setChannelName("Blizzard News");
        template.setTemplateSchemaJson("""
                {"type":"object","required":[],"properties":{}}
                """);
        template.setConfigJson("""
                {"providerType":"rss-bridge","runtimeProviderType":"rsshub",
                 "routeTemplate":"/blizzard/news/en-US","sourceName":"Blizzard News"}
                """);
        String feedUrl = "rsshub://blizzard/news/en-US";
        InspirationFollowVO expected = InspirationFollowVO.builder().followId(103L).build();

        stubSuccessfulCreation(context, template, feedUrl, "article", "d".repeat(64), expected);

        InspirationFollowVO actual = service.createSubscription(context, form);

        ArgumentCaptor<HotspotFetchChannelDTO> channelCaptor =
                ArgumentCaptor.forClass(HotspotFetchChannelDTO.class);
        verify(fetchService).previewResult(any(), channelCaptor.capture(), eq(30));
        assertThat(channelCaptor.getValue().rawConfigJson())
                .contains("\"route\":\"/blizzard/news/en-US\"");
        assertThat(actual).isSameAs(expected);
    }

    @Test
    void acceptsOneEnabledAnyOfRequiredParameter() {
        HotspotSubscriptionProviderProperties properties = new HotspotSubscriptionProviderProperties();
        properties.setRssBridgeBaseUrl("https://rssbridge.example.com/");
        InspirationTemplateSubscriptionService service = service(properties);
        WorkspaceRequestContext context = context();
        InspirationTemplateSubscriptionForm form = form(
                3207L,
                "audio",
                Map.of("suis", "true")
        );
        TbInspirationChannel template = template();
        template.setId(3207L);
        template.setEntryType("bridge_template");
        template.setChannelName("Yorushika");
        template.setTemplateSchemaJson("""
                {"type":"object","required":[],"anyOfRequired":["n-buna","suis","yorushika"],
                 "properties":{"n-buna":{"type":"string"},"suis":{"type":"string"},
                 "yorushika":{"type":"string","default":"true"}}}
                """);
        template.setConfigJson("""
                {"providerType":"rss-bridge","route":"YorushikaBridge",
                 "bridgeName":"YorushikaBridge",
                 "bridgeContext":"Only selected categories","sourceName":"Yorushika"}
                """);
        String feedUrl = "https://rssbridge.example.com/?action=display&bridge=YorushikaBridge"
                + "&context=Only%20selected%20categories&suis=true&format=Atom";
        InspirationFollowVO expected = InspirationFollowVO.builder().followId(104L).build();

        stubSuccessfulCreation(context, template, feedUrl, "audio", "e".repeat(64), expected);

        assertThat(service.createSubscription(context, form)).isSameAs(expected);
    }

    @Test
    void rejectsMissingAnyOfRequiredParameters() {
        InspirationTemplateSubscriptionService service = service(new HotspotSubscriptionProviderProperties());
        WorkspaceRequestContext context = context();
        InspirationTemplateSubscriptionForm form = form(
                3208L,
                "audio",
                Map.of("n-buna", "false", "suis", "0")
        );
        TbInspirationChannel template = template();
        template.setId(3208L);
        template.setEntryType("bridge_template");
        template.setTemplateSchemaJson("""
                {"type":"object","required":[],"anyOfRequired":["n-buna","suis","yorushika"],
                 "properties":{"n-buna":{"type":"string"},"suis":{"type":"string"},
                 "yorushika":{"type":"string"}}}
                """);

        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        when(channelMapper.selectById(3208L)).thenReturn(template);

        assertThatThrownBy(() -> service.createSubscription(context, form))
                .isInstanceOf(com.pip.studio.common.exception.BusinessException.class);
    }

    @Test
    void rejectsMissingRequiredParameterEvenWhenSchemaContainsDefault() {
        InspirationTemplateSubscriptionService service = service(new HotspotSubscriptionProviderProperties());
        WorkspaceRequestContext context = context();
        InspirationTemplateSubscriptionForm form = form(3209L, "article", Map.of());
        TbInspirationChannel template = template();
        template.setId(3209L);
        template.setTemplateSchemaJson("""
                {"type":"object","required":["language"],"properties":{
                  "language":{"type":"string","minLength":1,"default":"en"}
                }}
                """);

        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        when(channelMapper.selectById(3209L)).thenReturn(template);

        assertThatThrownBy(() -> service.createSubscription(context, form))
                .isInstanceOf(com.pip.studio.common.exception.BusinessException.class);
    }

    @Test
    void rendersOfficialFeedUrlTemplateWithNestedPathParameter() {
        InspirationTemplateSubscriptionService service = service(new HotspotSubscriptionProviderProperties());
        WorkspaceRequestContext context = context();
        InspirationTemplateSubscriptionForm form = form(
                3210L,
                "article",
                Map.of("feed", "high-tech/actualites")
        );
        TbInspirationChannel template = template();
        template.setId(3210L);
        template.setEntryType("bridge_template");
        template.setChannelName("Futura-Sciences");
        template.setTemplateSchemaJson("""
                {"type":"object","required":["feed"],"properties":{
                  "feed":{"type":"string","minLength":1}
                }}
                """);
        template.setConfigJson("""
                {"providerType":"rss-bridge","runtimeProviderType":"direct",
                 "feedUrlTemplate":"https://www.futura-sciences.com/rss/{feed}.xml",
                 "sourceName":"Futura-Sciences"}
                """);
        String feedUrl = "https://www.futura-sciences.com/rss/high-tech/actualites.xml";
        InspirationFollowVO expected = InspirationFollowVO.builder().followId(105L).build();

        stubSuccessfulCreation(context, template, feedUrl, "article", "f".repeat(64), expected);

        assertThat(service.createSubscription(context, form)).isSameAs(expected);
    }

    private InspirationTemplateSubscriptionService service(HotspotSubscriptionProviderProperties properties) {
        return new InspirationTemplateSubscriptionService(
                channelMapper,
                fetchService,
                identityService,
                persistenceService,
                workspaceService,
                properties
        );
    }

    private WorkspaceRequestContext context() {
        return WorkspaceRequestContext.builder()
                .workspaceId(10L)
                .operatorUserId(20L)
                .build();
    }

    private InspirationTemplateSubscriptionForm form(
            Long templateChannelId,
            String inspirationType,
            Map<String, String> parameters
    ) {
        InspirationTemplateSubscriptionForm form = new InspirationTemplateSubscriptionForm();
        form.setTemplateChannelId(templateChannelId);
        form.setInspirationType(inspirationType);
        form.setParameters(parameters);
        return form;
    }

    private void stubSuccessfulCreation(
            WorkspaceRequestContext context,
            TbInspirationChannel template,
            String feedUrl,
            String inspirationType,
            String parameterHash,
            InspirationFollowVO expected
    ) {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        when(channelMapper.selectById(template.getId())).thenReturn(template);
        if (template.getConfigJson().contains("runtimeProviderType\":\"rsshub")) {
            when(identityService.canonicalSourceUrl("https://rsshub.example.com/"))
                    .thenReturn("https://rsshub.example.com/");
        } else if (template.getConfigJson().contains("providerType\":\"rss-bridge")
                && !template.getConfigJson().contains("runtimeProviderType\":\"direct")) {
            when(identityService.canonicalSourceUrl("https://rssbridge.example.com/"))
                    .thenReturn("https://rssbridge.example.com/");
        }
        when(identityService.canonicalSourceUrl(feedUrl)).thenReturn(feedUrl);
        when(fetchService.previewResult(any(), any(), eq(30))).thenReturn(successfulResult(template.getId(), feedUrl));
        when(identityService.sha256(any())).thenReturn(parameterHash);
        when(persistenceService.createOrReuseTemplateInstance(
                eq(context),
                eq(template),
                eq(feedUrl),
                any(),
                eq(inspirationType),
                any(),
                eq(parameterHash),
                any(),
                any(),
                any()
        )).thenReturn(expected);
    }

    private HotspotFetchResult successfulResult(Long templateId, String feedUrl) {
        return new HotspotFetchResult(
                "template-rss-validation-" + templateId,
                "RSS",
                "",
                List.of(HotspotTestFixtures.sourceItem(
                        "item",
                        "Item",
                        "https://example.com/item",
                        "",
                        0,
                        "",
                        "",
                        false,
                        "",
                        0,
                        "",
                        "{}",
                        "",
                        "",
                        ""
                )),
                false,
                false,
                "",
                "",
                "",
                "",
                "{\"finalRequestUrl\":\"" + feedUrl + "\"}"
        );
    }
}
