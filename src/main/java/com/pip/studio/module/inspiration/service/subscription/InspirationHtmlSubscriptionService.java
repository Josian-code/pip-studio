package com.pip.studio.module.inspiration.service.subscription;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchChannelDTO;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchedItem;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchResult;
import com.pip.studio.module.inspiration.model.form.InspirationHtmlSubscriptionForm;
import com.pip.studio.module.inspiration.model.vo.InspirationFollowVO;
import com.pip.studio.module.inspiration.model.vo.InspirationHtmlSubscriptionPreviewVO;
import com.pip.studio.module.inspiration.model.vo.InspirationSourceSampleVO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotSourceFetchService;
import com.pip.studio.module.inspiration.service.hotspot.HotspotIdentityService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import com.pip.studio.module.inspiration.service.ops.RssHubHtmlTransform;
import com.pip.studio.module.inspiration.service.ops.HotspotSubscriptionProviderProperties;

import java.net.URI;
import java.util.List;
import java.util.Set;

/**
 * 用户网页转 RSS 服务，复用统一 HTML adapter 完成 selector 建议、预览和频道创建。
 */
@Service
@RequiredArgsConstructor
public class InspirationHtmlSubscriptionService {

    private static final int PREVIEW_LIMIT = InspirationSubscriptionQueryService.DEFAULT_LIMIT;
    private static final int MAX_SELECTOR_LENGTH = 512;
    private static final Set<String> TYPES = Set.of("article", "social", "image", "audio", "video");

    private final HotspotSourceFetchService sourceFetchService;
    private final HotspotIdentityService identityService;
    private final InspirationCustomSubscriptionPersistenceService persistenceService;
    private final WorkspaceService workspaceService;
    private com.pip.studio.module.inspiration.service.ops.InspirationNewsConfigService configService;

    /** 注入前台网页转换开关；不限制已鉴权的后台配方检测。 */
    @org.springframework.beans.factory.annotation.Autowired
    public void setConfigService(com.pip.studio.module.inspiration.service.ops.InspirationNewsConfigService service) {
        this.configService = service;
    }

    private void requireHtmlEnabled() {
        persistenceService.requireSourceCreation(false);
        if (configService != null && !configService.effectiveConfig("subscription").path("workspaceHtmlToRssEnabled").asBoolean()) {
            throw new BusinessException(Code.INSPIRATION_HTML_RECIPE_INVALID, "网页转 RSS 已由管理员关闭");
        }
    }

    /**
     * 预览网页转 RSS 结果。selector 为空时由 HTML adapter 自动建议确定性配方。
     */
    public InspirationHtmlSubscriptionPreviewVO preview(
            WorkspaceRequestContext context,
            InspirationHtmlSubscriptionForm form
    ) {
        requireContext(context);
        requireHtmlEnabled();
        HtmlRecipe recipe = normalize(form);
        String feedUrl = RssHubHtmlTransform.address(recipe.normalizedUrl(), form);
        var config = HotspotSubscriptionProviderProperties.sourceConfig(feedUrl, recipe.name());
        var request = new HotspotFetchChannelDTO("html-transform-preview", recipe.name(), "rss", recipe.homeUrl(), config.toString());
        HotspotFetchResult result = sourceFetchService.previewResult(context, request, PREVIEW_LIMIT);
        if (result == null || result.items().isEmpty()) {
            throw new BusinessException(Code.INSPIRATION_HTML_RECIPE_INVALID, "没有识别到条目，请检查转换规则");
        }
        JsonNode diagnostic = JsonPayloads.parseJson(result.diagnosticJson());
        return InspirationHtmlSubscriptionPreviewVO.builder().normalizedUrl(recipe.normalizedUrl()).feedUrl(feedUrl)
                .suggestedName(firstNotBlank(clean(form.getName()), diagnostic.path("feedMetadata").path("title").asText(""),
                        diagnostic.path("pageTitle").asText(""), recipe.name()))
                .samples(InspirationSourceSampleVO.from(result.items(), PREVIEW_LIMIT)).sampleCount(result.items().size()).build();
    }

    /** 不写入渠道或关注关系，供已鉴权的前后台入口共用。 */
    public InspirationHtmlSubscriptionPreviewVO previewRecipe(InspirationHtmlSubscriptionForm form) {

        HtmlRecipe recipe = normalize(form);
        HotspotFetchResult result;
        try {
            result = sourceFetchService.previewResult(null, fetchChannel(recipe), PREVIEW_LIMIT);
        } catch (RuntimeException ex) {
            throw new BusinessException(
                    Code.INSPIRATION_HTML_RECIPE_INVALID,
                    "无法按当前网页结构生成订阅预览",
                    ex
            );
        }
        if (result == null || result.items() == null || result.items().isEmpty()) {
            throw new BusinessException(
                    Code.INSPIRATION_HTML_RECIPE_INVALID,
                    "没有识别到可订阅条目，请调整高级 selector"
            );
        }
        JsonNode diagnostic = JsonPayloads.parseJson(result.diagnosticJson());
        return InspirationHtmlSubscriptionPreviewVO.builder()
                .normalizedUrl(recipe.normalizedUrl())
                .suggestedName(firstNotBlank(diagnostic.path("pageTitle").asText(""), recipe.name()))
                .itemSelector(resolved(diagnostic, "resolvedItemSelector", recipe.itemSelector()))
                .titleSelector(resolved(diagnostic, "resolvedTitleSelector", recipe.titleSelector()))
                .titleAttribute(recipe.titleAttribute())
                .linkSelector(resolved(diagnostic, "resolvedUrlSelector", recipe.linkSelector()))
                .linkAttribute(resolved(diagnostic, "resolvedUrlAttribute", recipe.linkAttribute()))
                .summarySelector(resolved(diagnostic, "resolvedSummarySelector", recipe.summarySelector()))
                .summaryAttribute(recipe.summaryAttribute())
                .contentSelector(recipe.contentSelector())
                .encoding(recipe.encoding())
                .publishedTimeSelector(resolved(
                        diagnostic,
                        "resolvedPublishedAtSelector",
                        recipe.publishedTimeSelector()
                ))
                .publishedTimeAttribute(resolved(
                        diagnostic,
                        "resolvedPublishedAtAttribute",
                        recipe.publishedTimeAttribute()
                ))
                .imageSelector(resolved(diagnostic, "resolvedImageSelector", recipe.imageSelector()))
                .imageAttribute(resolved(diagnostic, "resolvedImageAttribute", recipe.imageAttribute()))
                .sampleCount(result.items().size())
                .samples(InspirationSourceSampleVO.from(result.items(), PREVIEW_LIMIT))
                .build();
    }

    public String configFor(InspirationHtmlSubscriptionForm form, InspirationHtmlSubscriptionPreviewVO preview) {
        return config(normalize(form), preview.getItemSelector(), preview.getTitleSelector(),
                preview.getLinkSelector(), preview.getLinkAttribute(), preview.getSummarySelector(),
                preview.getPublishedTimeSelector(), preview.getPublishedTimeAttribute(),
                preview.getImageSelector(), preview.getImageAttribute(), false).toString();
    }

    /**
     * 优先复用 System 网页订阅，否则在当前 Workspace 创建或复用频道并关注。
     */
    public InspirationFollowVO create(
            WorkspaceRequestContext context,
            InspirationHtmlSubscriptionForm form
    ) {
        WorkspaceRequestContext safeContext = requireContext(context);
        if (form == null) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        if (form.getCustomTitle() == null && !clean(form.getName()).isBlank()) form.setCustomTitle(form.getName());
        form.validateSettings();
        HtmlRecipe requestRecipe = normalize(form);
        InspirationHtmlSubscriptionPreviewVO preview = preview(safeContext, form);
        requireHtmlEnabled();
        return persistenceService.createOrReuse(safeContext, preview.getFeedUrl(), preview.getSuggestedName(),
                requestRecipe.inspirationType(), requestRecipe.homeUrl(), form, JsonPayloads.objectNode());
    }

    private HotspotFetchChannelDTO fetchChannel(HtmlRecipe recipe) {
        ObjectNode config = config(
                recipe,
                recipe.itemSelector(),
                recipe.titleSelector(),
                recipe.linkSelector(),
                recipe.linkAttribute(),
                recipe.summarySelector(),
                recipe.publishedTimeSelector(),
                recipe.publishedTimeAttribute(),
                recipe.imageSelector(),
                recipe.imageAttribute(),
                recipe.itemSelector().isBlank()
        );
        return new HotspotFetchChannelDTO(
                "custom-html-rss-preview",
                recipe.name(),
                "html",
                recipe.homeUrl(),
                JsonPayloads.toJsonString(config),
                "",
                "",
                "feed",
                "",
                "",
                "",
                "",
                PREVIEW_LIMIT,
                "",
                null,
                "html",
                false,
                true,
                recipe.inspirationType()
        );
    }

    private ObjectNode config(
            HtmlRecipe recipe,
            String itemSelector,
            String titleSelector,
            String linkSelector,
            String linkAttribute,
            String summarySelector,
            String publishedTimeSelector,
            String publishedTimeAttribute,
            String imageSelector,
            String imageAttribute,
            boolean autoSuggest
    ) {
        ObjectNode config = JsonPayloads.objectNode();
        config.put("pageUrl", recipe.normalizedUrl());
        config.put("sourceName", recipe.name());
        config.put("itemSelector", clean(itemSelector));
        config.put("titleSelector", clean(titleSelector));
        config.put("titleAttribute", recipe.titleAttribute());
        config.put("urlSelector", clean(linkSelector));
        config.put("urlAttribute", blankDefault(linkAttribute, "href"));
        config.put("summarySelector", clean(summarySelector));
        config.put("summaryAttribute", recipe.summaryAttribute());
        config.put("detailContentSelector", recipe.contentSelector());
        config.put("encoding", recipe.encoding());
        config.put("publishedAtSelector", clean(publishedTimeSelector));
        config.put("publishedAtAttribute", clean(publishedTimeAttribute));
        config.put("imageSelector", clean(imageSelector));
        config.put("imageAttribute", clean(imageAttribute));
        config.put("autoSuggestSelectors", autoSuggest);
        config.put("respectRobots", true);
        config.put("queryMatched", false);
        config.put("collectionMode", "feed");
        return config;
    }

    private HtmlRecipe normalize(InspirationHtmlSubscriptionForm form) {
        String url = clean(form == null ? "" : form.getUrl());
        URI uri;
        try {
            uri = URI.create(url);
        } catch (Exception ex) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        String scheme = clean(uri.getScheme()).toLowerCase();
        if (!Set.of("http", "https").contains(scheme) || clean(uri.getHost()).isBlank()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        String type = clean(form == null ? "" : form.getInspirationType()).toLowerCase();
        if (!TYPES.contains(type)) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        String name = clean(form == null ? "" : form.getName());
        if (name.isBlank()) {
            name = uri.getHost();
        }
        if (name.length() > 255) {
            name = name.substring(0, 255);
        }
        return new HtmlRecipe(
                identityService.canonicalSourceUrl(url),
                name,
                type,
                scheme + "://" + uri.getAuthority(),
                selector(form == null ? "" : form.getItemSelector()),
                selector(form == null ? "" : form.getTitleSelector()),
                selector(form == null ? "" : form.getLinkSelector()),
                selector(form == null ? "href" : form.getLinkAttribute()),
                selector(form == null ? "" : form.getSummarySelector()),
                selector(form == null ? "" : form.getPublishedTimeSelector()),
                selector(form == null ? "" : form.getPublishedTimeAttribute()),
                selector(form == null ? "" : form.getImageSelector()),
                selector(form == null ? "" : form.getImageAttribute()),
                selector(form == null ? "" : form.getTitleAttribute()),
                selector(form == null ? "" : form.getSummaryAttribute()),
                selector(form == null ? "" : form.getContentSelector()),
                encoding(form == null ? "" : form.getEncoding())
        );
    }

    private String encoding(String value) {
        String text = clean(value);
        if (text.isBlank()) return "";
        try {
            return java.nio.charset.Charset.forName(text).name();
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "不支持的网页字符编码");
        }
    }

    private List<InspirationSourceSampleVO> samples(List<HotspotFetchedItem> items) {
        return items.stream()
                .filter(item -> item != null && !clean(item.title()).isBlank())
                .limit(PREVIEW_LIMIT)
                .map(item -> InspirationSourceSampleVO.builder()
                        .title(clean(item.title()))
                        .url(clean(item.url()))
                        .publishedAt(clean(item.publishedAt()))
                        .build())
                .toList();
    }

    private WorkspaceRequestContext requireContext(WorkspaceRequestContext context) {
        if (context == null
                || context.getWorkspaceId() == null
                || context.getOperatorUserId() == null
                || !workspaceService.isActiveMember(context.getWorkspaceId(), context.getOperatorUserId())) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
        return context;
    }

    private String selector(String value) {
        String text = clean(value);
        if (text.length() > MAX_SELECTOR_LENGTH) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return text;
    }

    private String resolved(JsonNode diagnostic, String field, String fallback) {
        return firstNotBlank(JsonPayloads.textField(diagnostic, field), fallback);
    }

    private String blankDefault(String value, String fallback) {
        String text = clean(value);
        return text.isBlank() ? fallback : text;
    }

    private String firstNotBlank(String... values) {
        if (values == null) {
            return "";
        }
        for (String value : values) {
            String text = clean(value);
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }

    private record HtmlRecipe(
            String normalizedUrl,
            String name,
            String inspirationType,
            String homeUrl,
            String itemSelector,
            String titleSelector,
            String linkSelector,
            String linkAttribute,
            String summarySelector,
            String publishedTimeSelector,
            String publishedTimeAttribute,
            String imageSelector,
            String imageAttribute,
            String titleAttribute,
            String summaryAttribute,
            String contentSelector,
            String encoding
    ) {
    }
}
