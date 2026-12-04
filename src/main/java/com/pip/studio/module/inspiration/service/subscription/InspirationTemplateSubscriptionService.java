package com.pip.studio.module.inspiration.service.subscription;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.HotspotConfiguredEndpointResolver;
import com.pip.studio.module.external.hotspot.HotspotFetchEvidenceException;
import com.pip.studio.module.external.hotspot.HotspotUpstreamRateLimitException;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchChannelDTO;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchResult;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.model.form.InspirationTemplateSubscriptionForm;
import com.pip.studio.module.inspiration.model.vo.InspirationFollowVO;
import com.pip.studio.module.inspiration.model.vo.InspirationSourceRecognitionVO;
import com.pip.studio.module.inspiration.model.vo.InspirationSourceSampleVO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotIdentityService;
import com.pip.studio.module.inspiration.service.hotspot.HotspotSourceFetchService;
import com.pip.studio.module.inspiration.service.ops.HotspotSubscriptionProviderProperties;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 参数化 RSS 模板订阅服务，负责模板校验、URL 渲染、受限验证和实例持久化。
 */
@Service
@RequiredArgsConstructor
public class InspirationTemplateSubscriptionService {

    // 用户订阅模板实例时允许选择的灵感分类。
    private static final Set<String> TYPES = Set.of("article", "social", "image", "audio", "video");
    // 可以被实例化的系统订阅模板类型。
    private static final Set<String> TEMPLATE_ENTRY_TYPES = Set.of(
            "route_template",
            "account_template",
            "bridge_template"
    );
    // 大括号和可选 URL 编码模板参数的匹配规则。
    private static final Pattern CURLY_PLACEHOLDER = Pattern.compile(
            "\\{(?:(urlEncode):)?([A-Za-z][A-Za-z0-9_]*)}"
    );
    // RSSHub 路由参数匹配规则，兼容 :id、:id? 和 :path{.+}?。
    private static final Pattern ROUTE_PLACEHOLDER = Pattern.compile(
            "(/?):([A-Za-z0-9_]+)(?:\\{([^}]*)})?(\\?)?"
    );
    // 模板实例验证时最多读取的样例条数。
    private static final int VALIDATION_SAMPLE_LIMIT = InspirationSubscriptionQueryService.DEFAULT_LIMIT;
    // 单个模板允许提交的最大参数数量。
    private static final int MAX_PARAMETER_COUNT = 32;
    // 单个模板参数允许的最大字符数。
    private static final int MAX_PARAMETER_VALUE_LENGTH = 512;
    // 用户自定义订阅名称允许的最大字符数。
    private static final int MAX_NAME_LENGTH = 255;

    private final TbInspirationChannelMapper channelMapper;
    private final HotspotSourceFetchService sourceFetchService;
    private final HotspotIdentityService identityService;
    private final InspirationCustomSubscriptionPersistenceService persistenceService;
    private final WorkspaceService workspaceService;
    private final HotspotSubscriptionProviderProperties providerProperties;

    /**
     * 将系统 RSS 参数模板实例化为隐藏的共享频道，创建或复用用户关注，并触发首次采集。
     *
     * @param context 当前 Workspace 请求上下文
     * @param form    模板参数和用户灵感类型
     * @return 创建或复用后的关注关系
     */
    public InspirationFollowVO createSubscription(
            WorkspaceRequestContext context,
            InspirationTemplateSubscriptionForm form
    ) {
        PreparedTemplate prepared = prepare(context, form, false);
        return persistenceService.createOrReuseTemplateInstance(context, prepared.template(), prepared.url(),
                prepared.name(), form.getInspirationType(), prepared.homeUrl(), prepared.parameterHash(),
                prepared.parametersJson(), form,
                prepared.metadata());
    }

    public InspirationSourceRecognitionVO preview(
            WorkspaceRequestContext context, InspirationTemplateSubscriptionForm form) {
        PreparedTemplate prepared = prepare(context, form, true);
        if (prepared.result() == null) {
            return InspirationSourceRecognitionVO.builder().status("feed_pending").normalizedUrl(prepared.url())
                    .suggestedName(prepared.name()).homeUrl(prepared.homeUrl()).sampleCount(0).htmlDiscovered(false)
                    .message("上游暂时无法提供帖子。可以先订阅，后台会按采集计划重试。").build();
        }
        JsonNode metadata = prepared.metadata();
        return InspirationSourceRecognitionVO.builder()
                .status("feed_ready").normalizedUrl(prepared.url()).suggestedName(prepared.name())
                .description(metadata.path("description").asText("")).iconUrl(metadata.path("iconUrl").asText(""))
                .homeUrl(prepared.homeUrl()).htmlDiscovered(false)
                .recommendedType(InspirationChannelCatalogService.recommendedType(prepared.result().items()))
                .sampleCount(prepared.result().items().size()).message("模板来源预览成功")
                .samples(InspirationSourceSampleVO.from(prepared.result().items(), VALIDATION_SAMPLE_LIMIT)).build();
    }

    private PreparedTemplate prepare(WorkspaceRequestContext context, InspirationTemplateSubscriptionForm form, boolean preview) {
        requireContext(context);
        persistenceService.requireSourceCreation(false);
        if (form == null) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        form.validateSettings();
        TbInspirationChannel template = requireTemplate(form.getTemplateChannelId());
        requireInspirationType(form.getInspirationType());
        Map<String, String> parameters = requireParameters(
                template.getTemplateSchemaJson(),
                form.getParameters()
        );
        JsonNode config = requireObject(template.getConfigJson());
        RenderedFeed renderedFeed = renderFeedUrl(template, config, parameters);
        String requestedUrl = renderedFeed.url();
        String subject = subscriptionSubject(template, parameters);
        String channelName = channelName(template, config, subject, parameters);
        String normalizedRequestedUrl = identityService.canonicalSourceUrl(requestedUrl);
        ObjectNode instanceParameters = instanceParameters(renderedFeed, parameters);
        String instanceParametersJson = JsonPayloads.toJsonString(instanceParameters);
        String instanceParameterHash = identityService.sha256(instanceParametersJson);
        PreparedTemplate pending = null;
        if (requestedUrl.startsWith("rsshub://") && !HotspotConfiguredEndpointResolver.publicXTimelineFeedUrl(
                renderedFeed.providerType(), "/" + requestedUrl.substring("rsshub://".length())).isEmpty()) {
            pending = new PreparedTemplate(template, normalizedRequestedUrl, channelName,
                    renderedHomeUrl(template, config, parameters), instanceParameterHash, instanceParametersJson, null);
            // 关注的是固定账号路由；保存时不再次请求刚预览过、可能正在限流的时间线。
            if (!preview) return pending;
        } else if ("rsshub".equals(renderedFeed.providerType())) {
            providerBaseUrl("rsshub");
        }
        HotspotFetchResult validation;
        try {
            validation = sourceFetchService.previewResult(context,
                    fetchChannel(template, channelName, normalizedRequestedUrl, instanceParameters), VALIDATION_SAMPLE_LIMIT);
        } catch (HotspotUpstreamRateLimitException ex) {
            if (pending != null) return pending;
            throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED, "上游请求过于频繁，请稍后重试", ex);
        } catch (HotspotFetchEvidenceException ex) {
            if (pending != null && ex.statusCode() == 503) return pending;
            if (ex.statusCode() == 503 && requestedUrl.startsWith("rsshub://twitter/user/")) {
                throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED,
                        "暂时无法读取这个 X 账号的时间线（503）。请确认用户名及账号是否公开，稍后重试。", ex);
            }
            if (ex.codeInt() == Code.HOTSPOT_SOURCE_PARSE_FAILED.getCode()) {
                throw new BusinessException(Code.HOTSPOT_SOURCE_PARSE_FAILED, ex);
            }
            if ("fxtwitter".equals(config.path("providerType").asText()) && ex.statusCode() >= 400) {
                throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED,
                        template.getChannelName() + "暂时无法读取（HTTP " + ex.statusCode() + "）。请确认填写的参数，稍后重试。", ex);
            }
            throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED, ex);
        }
        if (validation == null || validation.items() == null || validation.items().isEmpty()
                && !JsonPayloads.parseJson(validation.diagnosticJson()).path("feedParsed").asBoolean(false)) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_EMPTY_RESULT);
        }
        String finalRequestUrl = JsonPayloads.textField(
                JsonPayloads.parseJson(validation.diagnosticJson()),
                "resolvedFeedUrl"
        );
        String normalizedUrl = identityService.canonicalSourceUrl(
                !"direct".equals(renderedFeed.providerType()) || finalRequestUrl.isBlank()
                        ? normalizedRequestedUrl : finalRequestUrl);
        JsonNode metadata = JsonPayloads.parseJson(validation.diagnosticJson()).path("feedMetadata");
        return new PreparedTemplate(template, normalizedUrl,
                subject.isBlank() ? firstNotBlank(metadata.path("title").asText(""), channelName) : channelName,
                firstNotBlank(metadata.path("homeUrl").asText(""), renderedHomeUrl(template, config, parameters)),
                instanceParameterHash, instanceParametersJson, validation);
    }

    private TbInspirationChannel requireTemplate(Long templateChannelId) {
        if (templateChannelId == null || templateChannelId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        TbInspirationChannel template = channelMapper.selectById(templateChannelId);
        if (template == null
                || !"system".equals(clean(template.getSourceScope()))
                || !"rss".equals(clean(template.getSourceKind()))
                || !Boolean.TRUE.equals(template.getSubscriptionEnabled())
                || !TEMPLATE_ENTRY_TYPES.contains(clean(template.getEntryType()))
                || !Boolean.TRUE.equals(template.getSubscriptionCatalogVisible())
                || Boolean.TRUE.equals(template.getFollowable())
                || !"manual".equals(clean(template.getCollectPolicy()))
                || !"rss".equals(clean(template.getCollectMode()))
                || !"allowed".equals(clean(template.getComplianceStatus()))
                || template.getPlatformId() == null) {
            throw new BusinessException(Code.RESOURCE_NOT_FOUND);
        }
        if (!InspirationSubscriptionAvailabilityPolicy.evaluate(template).available()) {
            throw new BusinessException(
                    Code.PARAM_VERIFY_FAILED,
                    InspirationSubscriptionAvailabilityPolicy.MAINTENANCE_MESSAGE
            );
        }
        return template;
    }

    private Map<String, String> requireParameters(String schemaJson, Map<String, String> submitted) {
        JsonNode schema = requireObject(schemaJson);
        JsonNode properties = schema.get("properties");
        if (properties == null || !properties.isObject()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        Map<String, String> source = submitted == null ? Map.of() : submitted;
        if (source.size() > MAX_PARAMETER_COUNT) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        Set<String> allowedKeys = new java.util.HashSet<>();
        properties.fieldNames().forEachRemaining(allowedKeys::add);
        if (source.keySet().stream().anyMatch(key -> !allowedKeys.contains(clean(key)))) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        Set<String> required = new java.util.HashSet<>();
        JsonNode requiredNode = schema.get("required");
        if (requiredNode != null && requiredNode.isArray()) {
            requiredNode.forEach(item -> required.add(clean(item.asText())));
        }
        Set<String> anyOfRequired = new java.util.HashSet<>();
        JsonNode anyOfRequiredNode = schema.get("anyOfRequired");
        if (anyOfRequiredNode != null && anyOfRequiredNode.isArray()) {
            anyOfRequiredNode.forEach(item -> anyOfRequired.add(clean(item.asText())));
        }
        Map<String, String> result = new TreeMap<>();
        properties.fields().forEachRemaining(entry -> {
            String key = clean(entry.getKey());
            JsonNode property = entry.getValue();
            String value = clean(source.get(key));
            if (value.isBlank() && required.contains(key)) {
                throw new BusinessException(Code.PARAM_VERIFY_FAILED);
            }
            if (value.isBlank() && !anyOfRequired.contains(key)) {
                value = clean(JsonPayloads.textField(property, "default"));
            }
            if (value.isBlank()) {
                return;
            }
            int minLength = Math.max(0, JsonPayloads.intField(property, "minLength"));
            int configuredMax = JsonPayloads.intField(property, "maxLength");
            int maxLength = configuredMax <= 0
                    ? MAX_PARAMETER_VALUE_LENGTH
                    : Math.min(configuredMax, MAX_PARAMETER_VALUE_LENGTH);
            if (value.length() < minLength || value.length() > maxLength) {
                throw new BusinessException(Code.PARAM_VERIFY_FAILED);
            }
            String pattern = JsonPayloads.textField(property, "pattern");
            try {
                if (!pattern.isBlank() && !Pattern.compile(pattern).matcher(value).matches()) {
                    throw new BusinessException(Code.PARAM_VERIFY_FAILED);
                }
            } catch (java.util.regex.PatternSyntaxException ex) {
                throw new BusinessException(Code.PARAM_VERIFY_FAILED);
            }
            result.put(key, value);
        });
        if (!result.keySet().containsAll(required)) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        if (!anyOfRequired.isEmpty()) {
            boolean matched = false;
            for (String key : anyOfRequired) {
                String value = clean(source.get(key));
                if (!value.isBlank() && !Set.of("false", "0", "off", "no").contains(value.toLowerCase())) {
                    matched = true;
                    break;
                }
            }
            if (!matched) {
                throw new BusinessException(Code.PARAM_VERIFY_FAILED);
            }
        }
        return result;
    }

    private RenderedFeed renderFeedUrl(
            TbInspirationChannel template,
            JsonNode config,
            Map<String, String> parameters
    ) {
        Map<String, String> renderedParameters = withRouteParameters(
                template.getTemplateSchemaJson(),
                parameters, "/twitter/user/:id/:routeParams?".equals(config.path("routeTemplate").asText())
        );
        String urlTemplate = firstNotBlank(
                JsonPayloads.textField(config, "feedUrlTemplate"),
                JsonPayloads.textField(config, "urlTemplate")
        );
        if (!urlTemplate.isBlank()) {
            String url = renderTemplate(urlTemplate, renderedParameters);
            JsonNode fields = requireObject(template.getTemplateSchemaJson()).path("properties");
            List<String> query = new ArrayList<>();
            parameters.forEach((key, value) -> {
                if ("query".equals(fields.path(key).path("transport").asText())) {
                    query.add(urlEncode(key) + "=" + urlEncode(value));
                }
            });
            if (!query.isEmpty()) url += (url.contains("?") ? "&" : "?") + String.join("&", query);
            return new RenderedFeed(url, "direct");
        }
        String routeTemplate = firstNotBlank(
                JsonPayloads.textField(config, "routeTemplate"),
                JsonPayloads.textField(config, "route")
        );
        if (routeTemplate.isBlank()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        if (isHttpUrl(routeTemplate)) {
            return new RenderedFeed(
                    renderTemplate(routeTemplate, renderedParameters),
                    "direct"
            );
        }
        String providerType = providerType(template, config, routeTemplate);
        if ("rss-bridge".equals(providerType)) {
            providerBaseUrl(providerType);
            ObjectNode bridgeParameters = JsonPayloads.objectNode();
            parameters.forEach(bridgeParameters::put);
            bridgeParameters.put("providerType", providerType);
            ObjectNode bridgeConfig = HotspotSubscriptionProviderProperties.templateSourceConfig(
                    "", "", config, bridgeParameters);
            return new RenderedFeed(
                    JsonPayloads.parseJson(providerProperties.resolveRuntimeConfig(
                            JsonPayloads.toJsonString(bridgeConfig))).path("feedUrl").asText(""),
                    providerType
            );
        }
        String route = renderTemplate(routeTemplate, renderedParameters);
        return new RenderedFeed(
                "rsshub://" + route.replaceAll("^/+", ""),
                providerType
        );
    }

    private Map<String, String> withRouteParameters(
            String schemaJson,
            Map<String, String> parameters, boolean omitDefaults
    ) {
        JsonNode schema = requireObject(schemaJson);
        JsonNode routeParameterKeys = schema.get("routeParameterKeys");
        if (routeParameterKeys == null || !routeParameterKeys.isArray()) {
            return parameters;
        }
        List<String> encoded = new ArrayList<>();
        routeParameterKeys.forEach(item -> {
            String key = clean(item.asText());
            String value = clean(parameters.get(key));
            if (omitDefaults && value.equals(schema.path("properties").path(key).path("default").asText(""))) return;
            if (!key.isBlank() && !value.isBlank()) {
                encoded.add(urlEncode(key) + "=" + urlEncode(value));
            }
        });
        if (schema.path("routeParameterRequired").asBoolean(false) && encoded.isEmpty()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        if (encoded.isEmpty()) {
            return parameters;
        }
        Map<String, String> result = new TreeMap<>(parameters);
        result.put("routeParams", String.join("&", encoded));
        return result;
    }

    private String providerType(TbInspirationChannel template, JsonNode config, String routeTemplate) {
        String configured = firstNotBlank(
                JsonPayloads.textField(config, "runtimeProviderType"),
                JsonPayloads.textField(config, "providerType")
        ).toLowerCase();
        if (Set.of("rsshub", "rss-bridge").contains(configured)) {
            return configured;
        }
        if ("bridge_template".equals(clean(template.getEntryType()))
                || !routeTemplate.startsWith("/")) {
            return "rss-bridge";
        }
        return "rsshub";
    }

    private String providerBaseUrl(String providerType) {
        String configured = clean(providerProperties.baseUrl(providerType));
        if (configured.isBlank()) {
            throw new BusinessException(Code.HOTSPOT_SUBSCRIPTION_PROVIDER_UNAVAILABLE);
        }
        return requirePublicUrl(identityService.canonicalSourceUrl(configured));
    }

    private String renderTemplate(String template, Map<String, String> parameters) {
        String rendered = renderCurlyTemplate(template, parameters);
        rendered = renderRouteTemplate(rendered, parameters);
        return normalizeRenderedPath(rendered);
    }

    private String renderCurlyTemplate(String template, Map<String, String> parameters) {
        Matcher matcher = CURLY_PLACEHOLDER.matcher(template);
        StringBuffer result = new StringBuffer();
        while (matcher.find()) {
            String key = matcher.group(2);
            String value = parameters.get(key);
            if (value == null || value.isBlank()) {
                throw new BusinessException(Code.PARAM_VERIFY_FAILED);
            }
            String replacement = matcher.group(1) == null
                    ? encodeCatchAll(value)
                    : urlEncode(value);
            matcher.appendReplacement(result, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(result);
        if (CURLY_PLACEHOLDER.matcher(result).find()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return result.toString();
    }

    private String renderRouteTemplate(String template, Map<String, String> parameters) {
        Matcher matcher = ROUTE_PLACEHOLDER.matcher(template);
        StringBuffer result = new StringBuffer();
        boolean skippedOptional = false;
        while (matcher.find()) {
            String slash = matcher.group(1);
            String key = matcher.group(2);
            boolean catchAll = matcher.group(3) != null;
            String value = parameters.get(key);
            boolean optional = matcher.group(4) != null;
            if ((value == null || value.isBlank()) && !optional) {
                throw new BusinessException(Code.PARAM_VERIFY_FAILED);
            }
            if ((value == null || value.isBlank()) && optional) {
                skippedOptional = true;
            } else if (skippedOptional) {
                throw new BusinessException(Code.PARAM_VERIFY_FAILED);
            }
            String replacement = "";
            if (value != null && !value.isBlank()) {
                replacement = slash + (
                        "routeParams".equals(key)
                                ? value
                                : (catchAll ? encodeCatchAll(value) : urlEncode(value))
                );
            }
            matcher.appendReplacement(
                    result,
                    Matcher.quoteReplacement(replacement)
            );
        }
        matcher.appendTail(result);
        if (ROUTE_PLACEHOLDER.matcher(result).find()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return result.toString();
    }

    private String encodeCatchAll(String value) {
        return java.util.Arrays.stream(clean(value).split("/", -1))
                .map(this::urlEncode)
                .reduce((left, right) -> left + "/" + right)
                .orElse("");
    }

    private String normalizeRenderedPath(String value) {
        String rendered = clean(value);
        int schemeIndex = rendered.indexOf("://");
        String prefix = schemeIndex < 0 ? "" : rendered.substring(0, schemeIndex + 3);
        String remainder = schemeIndex < 0 ? rendered : rendered.substring(schemeIndex + 3);
        int queryIndex = remainder.indexOf('?');
        String path = queryIndex < 0 ? remainder : remainder.substring(0, queryIndex);
        String suffix = queryIndex < 0 ? "" : remainder.substring(queryIndex);
        path = path.replaceAll("/{2,}", "/");
        if (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        return prefix + path + suffix;
    }

    private boolean isHttpUrl(String value) {
        String route = clean(value).toLowerCase();
        return route.startsWith("http://") || route.startsWith("https://");
    }

    private static final Set<String> SUBJECT_KEYS = Set.of(
            "id", "owner", "repo", "repository", "keyword", "query", "topic", "tag", "slug",
            "channel", "channelId", "channel_id", "artist", "author", "name"
    );

    private String subscriptionSubject(TbInspirationChannel template, Map<String, String> parameters) {
        // 账号模板有时还要求选择显示模式，优先使用能标识账号的字段。
        for (String key : List.of("username", "screen_name", "screenName", "handle", "user", "uid", "userId")) {
            if (parameters.containsKey(key)) return parameters.get(key);
        }
        List<String> parts = new ArrayList<>();
        JsonNode schema = requireObject(template.getTemplateSchemaJson());
        for (JsonNode field : schema.path("required")) {
            String key = field.asText();
            if (SUBJECT_KEYS.contains(key) && parameters.containsKey(key)
                    && !"routeParams".equals(schema.path("properties").path(key).path("transport").asText())) {
                parts.add(parameters.get(key));
            }
        }
        return String.join("/", parts);
    }

    private String channelName(TbInspirationChannel template, JsonNode config, String subject, Map<String, String> parameters) {
        String name = firstNotBlank(JsonPayloads.textField(config, "sourceName"), template.getChannelName(), "RSS 订阅");
        if (!subject.isBlank()) {
            name = subject + " · " + name;
        } else if (!parameters.isEmpty()) {
            name += " · " + String.join("/", parameters.values());
        }
        int length = name.codePointCount(0, name.length());
        return length <= MAX_NAME_LENGTH ? name : name.substring(0, name.offsetByCodePoints(0, MAX_NAME_LENGTH));
    }

    private String renderedHomeUrl(
            TbInspirationChannel template,
            JsonNode config,
            Map<String, String> parameters
    ) {
        String homeUrlTemplate = JsonPayloads.textField(config, "homeUrlTemplate");
        if (!homeUrlTemplate.isBlank()) {
            return requirePublicUrl(identityService.canonicalSourceUrl(
                    renderCurlyTemplate(homeUrlTemplate, parameters)
            ));
        }
        return clean(template.getHomeUrl());
    }

    private HotspotFetchChannelDTO fetchChannel(
            TbInspirationChannel template,
            String channelName,
            String normalizedUrl,
            JsonNode parameters
    ) {
        ObjectNode config = HotspotSubscriptionProviderProperties.templateSourceConfig(
                normalizedUrl, channelName, JsonPayloads.parseJson(template.getConfigJson()), parameters);
        return new HotspotFetchChannelDTO(
                "template-rss-validation-" + template.getId(),
                channelName,
                "rss",
                clean(template.getHomeUrl()),
                JsonPayloads.toJsonString(config),
                "",
                "",
                "rss",
                "",
                "",
                "",
                "",
                VALIDATION_SAMPLE_LIMIT,
                clean(template.getTimezoneOverride())
        );
    }

    private ObjectNode instanceParameters(RenderedFeed renderedFeed, Map<String, String> parameters) {
        ObjectNode result = JsonPayloads.objectNode();
        if (!renderedFeed.providerType().isBlank() && !"direct".equals(renderedFeed.providerType())) {
            result.put("providerType", renderedFeed.providerType());
        }
        parameters.forEach(result::put);
        return result;
    }

    private JsonNode requireObject(String value) {
        JsonNode node = JsonPayloads.parseJson(value);
        if (node == null || !node.isObject()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return node;
    }

    private String requirePublicUrl(String value) {
        String url = clean(value);
        try {
            URI uri = URI.create(url);
            String scheme = clean(uri.getScheme()).toLowerCase();
            if (!Set.of("http", "https").contains(scheme) || clean(uri.getHost()).isBlank()) {
                throw new BusinessException(Code.PARAM_VERIFY_FAILED);
            }
            return url;
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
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

    private String requireInspirationType(String value) {
        String type = clean(value).toLowerCase();
        if (!TYPES.contains(type)) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return type;
    }

    private String urlEncode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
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

    private record RenderedFeed(String url, String providerType) {
    }

    private record PreparedTemplate(TbInspirationChannel template, String url, String name, String homeUrl,
                                    String parameterHash, String parametersJson, HotspotFetchResult result) {
        private JsonNode metadata() {
            return result == null ? JsonPayloads.objectNode() : JsonPayloads.parseJson(result.diagnosticJson()).path("feedMetadata");
        }
    }
}
