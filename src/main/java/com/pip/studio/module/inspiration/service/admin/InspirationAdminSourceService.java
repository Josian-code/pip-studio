package com.pip.studio.module.inspiration.service.admin;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.constant.BasicConstant;
import com.pip.studio.common.enums.HotspotJobTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.execution.model.form.CommandCreateForm;
import com.pip.studio.module.execution.model.form.JobCreateForm;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper;
import com.pip.studio.module.inspiration.entity.TbInspirationPlatform;
import com.pip.studio.module.inspiration.model.dto.InspirationOpmlPreviewEntry;
import com.pip.studio.module.inspiration.model.dto.InspirationOpmlPreviewSnapshot;
import com.pip.studio.module.inspiration.model.form.InspirationHtmlSubscriptionForm;
import com.pip.studio.module.inspiration.model.form.InspirationSourceRecognitionForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminChannelCreateForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminOpmlImportForm;
import com.pip.studio.module.inspiration.model.vo.InspirationOpmlPreviewItemVO;
import com.pip.studio.module.inspiration.model.vo.InspirationOpmlPreviewVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminBatchJobVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminSourcePreviewVO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotIdentityService;
import com.pip.studio.module.inspiration.service.subscription.InspirationChannelCatalogService;
import com.pip.studio.module.inspiration.service.subscription.InspirationHtmlSubscriptionService;
import com.pip.studio.module.inspiration.service.subscription.InspirationOpmlPreviewCacheService;
import com.pip.studio.module.inspiration.service.subscription.InspirationOpmlService;
import com.pip.studio.module.inspiration.service.subscription.InspirationSubscriptionSourceScopePolicy;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.net.URI;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** 管理员来源接入；复用前台解析，不复用前台创建关注的命令。 */
@Service
@RequiredArgsConstructor
public class InspirationAdminSourceService {
    private final InspirationChannelCatalogService catalogService;
    private final InspirationHtmlSubscriptionService htmlService;
    private final InspirationOpmlService opmlService;
    private final InspirationOpmlPreviewCacheService previewCache;
    private final InspirationSubscriptionSourceScopePolicy scopePolicy;
    private final HotspotIdentityService identityService;
    private final TbInspirationChannelMapper channelMapper;
    private final TbInspirationPlatformMapper platformMapper;
    private final CommandService commandService;
    private final JobService jobService;
    private final com.pip.studio.module.inspiration.service.hotspot.HotspotChannelValidationService validationService;

    public InspirationAdminSourcePreviewVO previewDraft(TbInspirationChannel draft) {
        if (!"executable_channel".equals(draft.getEntryType()) || "blocked".equals(draft.getComplianceStatus())) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "模板或合规阻断渠道不能联网预览");
        }
        if ("system".equals(draft.getSourceScope()) && draft.getSourceUrl() != null && !draft.getSourceUrl().isBlank()) {
            requirePublicUrl(draft.getSourceUrl());
        }
        var result = validationService.preview(draft);
        if (result == null || result.statusCode() < 200 || result.statusCode() >= 400
                || result.partial() || !result.errorCode().isBlank() || result.items().isEmpty()) {
            throw new BusinessException(Code.INSP_EXTERNAL_VALIDATION_FAILED, "草稿未通过来源访问或解析验证，原配置未修改");
        }
        return new InspirationAdminSourcePreviewVO("feed_ready",
                InspirationAdminCatalogQueryService.sanitizeUrl(draft.getSourceUrl()), draft.getChannelName(), "{}",
                result.items().stream().limit(8).map(item -> com.pip.studio.module.inspiration.model.vo.InspirationSourceSampleVO.builder()
                        .title(item.title()).url(InspirationAdminCatalogQueryService.sanitizeUrl(item.url()))
                        .publishedAt(item.publishedAt()).build()).toList());
    }

    public InspirationAdminSourcePreviewVO preview(InspirationAdminChannelCreateForm form) {
        requirePublicUrl(form.getSourceUrl());
        if ("html".equals(form.getSourceMode())) {
            JsonNode config = JsonPayloads.parseJson(form.getConfigJson());
            InspirationHtmlSubscriptionForm recipe = new InspirationHtmlSubscriptionForm();
            recipe.setUrl(form.getSourceUrl());
            recipe.setName(form.getChannelName());
            recipe.setInspirationType(form.getRecommendedInspirationType());
            recipe.setItemSelector(config.path("itemSelector").asText(""));
            recipe.setTitleSelector(config.path("titleSelector").asText(""));
            recipe.setTitleAttribute(config.path("titleAttribute").asText(""));
            recipe.setLinkSelector(config.path("urlSelector").asText(""));
            recipe.setLinkAttribute(config.path("urlAttribute").asText("href"));
            recipe.setSummarySelector(config.path("summarySelector").asText(""));
            recipe.setSummaryAttribute(config.path("summaryAttribute").asText(""));
            recipe.setContentSelector(config.path("detailContentSelector").asText(""));
            recipe.setEncoding(config.path("encoding").asText(""));
            recipe.setPublishedTimeSelector(config.path("publishedAtSelector").asText(""));
            recipe.setPublishedTimeAttribute(config.path("publishedAtAttribute").asText(""));
            recipe.setImageSelector(config.path("imageSelector").asText(""));
            recipe.setImageAttribute(config.path("imageAttribute").asText(""));
            var result = htmlService.previewRecipe(recipe);
            return new InspirationAdminSourcePreviewVO("feed_ready", result.getNormalizedUrl(),
                    result.getSuggestedName(), htmlService.configFor(recipe, result), result.getSamples());
        }
        if (!"rss".equals(form.getSourceMode())) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "新增仅支持 RSS 或 HTML 转 RSS");
        }
        InspirationSourceRecognitionForm request = new InspirationSourceRecognitionForm();
        request.setUrl(form.getSourceUrl());
        request.setName(form.getChannelName());
        request.setInspirationType(form.getRecommendedInspirationType());
        var result = catalogService.recognizeSource(request);
        requirePublicUrl(result.getNormalizedUrl());
        var config = com.pip.studio.module.inspiration.service.ops.HotspotSubscriptionProviderProperties
                .sourceConfig(result.getNormalizedUrl(), result.getSuggestedName());
        config.put("feedHomeUrl", result.getHomeUrl());
        config.put("feedDescription", result.getDescription());
        config.put("feedIconUrl", result.getIconUrl());
        config.put("feedRecommendedType", result.getRecommendedType());
        config.set("feedCandidates", JsonPayloads.toJsonNode(result.getFeedCandidates()));
        config.put("feedKind", "subscription");
        return new InspirationAdminSourcePreviewVO(result.getStatus(), result.getNormalizedUrl(),
                result.getSuggestedName(), config.toString(), result.getSamples());
    }

    /** 网络验证必须在渠道写入事务外执行；不能信任浏览器提供的预览结果。 */
    public void prepareCreate(InspirationAdminChannelCreateForm form) {
        var result = preview(form);
        if ("html_convertible".equals(result.status())) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "该网页未声明 RSS，请使用 HTML 转 RSS");
        }
        form.setSourceUrl(result.normalizedUrl());
        if (form.getChannelDescription() == null || form.getChannelDescription().isBlank()) {
            form.setChannelDescription(JsonPayloads.parseJson(result.configJson()).path("feedDescription").asText(""));
        }
        if (form.getChannelName() == null || form.getChannelName().isBlank()) form.setChannelName(result.suggestedName());
        if (form.getHomeUrl() == null || form.getHomeUrl().isBlank()) {
            URI uri = URI.create(result.normalizedUrl());
            String homeUrl = JsonPayloads.parseJson(result.configJson()).path("feedHomeUrl").asText("");
            form.setHomeUrl(!homeUrl.isBlank() ? homeUrl
                    : "rsshub".equals(uri.getScheme()) ? "" : uri.getScheme() + "://" + uri.getAuthority());
        }
        var identityConfig = (com.fasterxml.jackson.databind.node.ObjectNode) JsonPayloads.parseJson(result.configJson());
        identityConfig.remove("sourceName");
        form.setChannelKey("admin." + form.getSourceMode() + "." + identityService.sha256(
                result.normalizedUrl() + ("html".equals(form.getSourceMode()) ? identityConfig.toString() : "")).substring(0, 32));
        form.setSourceKind(form.getSourceMode());
        form.setCollectMode(form.getSourceMode());
        form.setAdapterCode("html".equals(form.getSourceMode()) ? "generic_html" : "generic_rss");
        form.setEntryType("executable_channel");
        form.setHotlistEnabled(false);
        form.setSubscriptionEnabled(true);
        form.setPrimaryHotlist(false);
        form.setTemplateSchemaJson("{}");
        form.setConfigJson(result.configJson());
    }

    public InspirationOpmlPreviewVO previewOpml(MultipartFile file, Long operatorUserId) {
        List<InspirationOpmlPreviewEntry> entries = new ArrayList<>();
        Set<String> urls = new HashSet<>();
        var parsed = opmlService.parse(file);
        if (parsed.isEmpty()) throw new BusinessException(Code.INSPIRATION_OPML_INVALID, "没有可导入的 RSS 地址");
        var hashes = parsed.stream().map(InspirationOpmlService.ParsedEntry::sourceUrlHash).distinct().toList();
        var routes = parsed.stream().filter(item -> item.valid() && item.feedUrl().startsWith("rsshub://"))
                .map(item -> "/" + item.feedUrl().substring("rsshub://".length())).distinct().toList();
        var existing = channelMapper.selectList(new QueryWrapper<TbInspirationChannel>()
                        .eq("f_source_scope", "system").isNull("f_workspace_id")
                        .eq("f_source_kind", "rss").eq("f_entry_type", "executable_channel")
                        .and(query -> {
                            query.in("f_source_url_hash", hashes);
                            if (!routes.isEmpty()) query.or(route -> route
                                    .eq("COALESCE(f_config_json ->> 'runtimeProviderType', f_config_json ->> 'providerType')", "rsshub")
                                    .in("COALESCE(f_config_json ->> 'route', f_config_json ->> 'routeTemplate')", routes));
                        }))
                .stream().collect(Collectors.toMap(channel -> {
                    if (channel.getSourceUrlHash() != null && !channel.getSourceUrlHash().isBlank()) return channel.getSourceUrlHash();
                    JsonNode config = JsonPayloads.parseJson(channel.getConfigJson());
                    String route = config.path("route").asText(config.path("routeTemplate").asText(""));
                    return identityService.sha256("rsshub://" + route.replaceAll("^/+", ""));
                }, TbInspirationChannel::getId, (a, b) -> a));
        for (var item : parsed) {
            String status = !item.valid() ? "invalid" : item.workspacePrivate() ? "blocked"
                    : !urls.add(item.feedUrl()) ? "duplicate"
                    : existing.containsKey(item.sourceUrlHash()) ? "existing" : "ready";
            entries.add(new InspirationOpmlPreviewEntry(identityService.sha256(item.feedUrl() + "\n" + entries.size()),
                    item.folderPath(), item.title(), "blocked".equals(status) ? "" : item.feedUrl(),
                    "blocked".equals(status) ? "" : item.homeUrl(), status, existing.get(item.sourceUrlHash())));
        }
        String token = "admin" + UUID.randomUUID().toString().replace("-", "");
        previewCache.save(new InspirationOpmlPreviewSnapshot(BasicConstant.SYSTEM_WORKSPACE_ID, operatorUserId, token, entries));
        return InspirationOpmlPreviewVO.builder().previewToken(token).totalCount(entries.size())
                .importableCount((int) entries.stream().filter(e -> "ready".equals(e.status())).count())
                .duplicateCount((int) entries.stream().filter(e -> "duplicate".equals(e.status())).count())
                .existingCount((int) entries.stream().filter(e -> "existing".equals(e.status())).count())
                .invalidCount((int) entries.stream().filter(e -> Set.of("invalid", "blocked").contains(e.status())).count())
                .expiresInSeconds((int) InspirationOpmlPreviewCacheService.TTL.toSeconds())
                .items(entries.stream().map(e -> InspirationOpmlPreviewItemVO.builder().itemKey(e.itemKey())
                        .title(e.title()).folderPath(e.folderPath()).feedUrl(e.feedUrl()).homeUrl(e.homeUrl())
                        .status(e.status()).reason(InspirationOpmlService.statusReason(e.status()))
                        .existingChannelId(e.existingChannelId()).build()).toList()).build();
    }

    @Transactional
    public InspirationAdminBatchJobVO importOpml(InspirationAdminOpmlImportForm form, Long operatorUserId) {
        var snapshot = requireImport(form.getPreviewToken(), operatorUserId);
        Set<String> ready = snapshot.items().stream().filter(e -> "ready".equals(e.status()))
                .map(InspirationOpmlPreviewEntry::itemKey).collect(Collectors.toSet());
        List<String> selected = form.getSelectedKeys().stream().distinct().sorted().toList();
        if (selected.isEmpty() || !ready.containsAll(selected)) throw new BusinessException(Code.INSP_INVALID_ARGUMENT);
        var overrides = form.getPlatformOverrides();
        if (overrides == null || !selected.containsAll(overrides.keySet())) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "平台覆盖只能用于已选的预览项");
        }
        Set<Long> platformIds = selected.stream()
                .map(key -> overrides.getOrDefault(key, form.getDefaults().getPlatformId()))
                .collect(Collectors.toSet());
        if (platformIds.stream().anyMatch(id -> id == null || id <= 0)) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "请为每个已选渠道指定平台或设置默认平台");
        }
        if (platformMapper.selectCount(Wrappers.<TbInspirationPlatform>lambdaQuery()
                .in(TbInspirationPlatform::getId, platformIds)) != platformIds.size()) {
            throw new BusinessException(Code.INSP_RESOURCE_NOT_FOUND, "所选平台已不存在，请重新选择");
        }
        previewCache.retainForImport(snapshot);
        var context = WorkspaceRequestContext.builder().workspaceId(BasicConstant.SYSTEM_WORKSPACE_ID)
                .operatorUserId(operatorUserId).memberRole("owner").requestSource("admin.inspiration.opml").build();
        var input = JsonPayloads.objectNode();
        input.put("previewToken", form.getPreviewToken());
        input.set("selectedKeys", JsonPayloads.toJsonNode(selected));
        input.set("defaults", JsonPayloads.toJsonNode(form.getDefaults()));
        input.set("platformOverrides", JsonPayloads.toJsonNode(new TreeMap<>(overrides)));
        String key = "admin-opml:" + operatorUserId + ":" + identityService.sha256(input.toString());
        var commandForm = new CommandCreateForm();
        commandForm.setWorkspaceId(BasicConstant.SYSTEM_WORKSPACE_ID);
        commandForm.setCommandType("inspiration.adminOpmlImport");
        commandForm.setCommandSource("admin.inspiration.news");
        commandForm.setIdempotencyKey(key);
        commandForm.setRequestJson(input.toString());
        commandForm.setRequiresConfirmation(false);
        commandForm.setRiskLevel("normal");
        commandForm.setMetaJson("{}");
        var command = commandService.createCommandRef(context, commandForm);
        var jobForm = new JobCreateForm();
        jobForm.setWorkspaceId(BasicConstant.SYSTEM_WORKSPACE_ID);
        jobForm.setCommandId(command.commandId());
        jobForm.setJobKey(key);
        jobForm.setJobType(HotspotJobTypeEnum.ADMIN_OPML_IMPORT.getValue());
        jobForm.setInputJson(input.toString());
        jobForm.setMessage("渠道导入已提交");
        jobForm.setTimeoutSeconds(1800);
        jobForm.setMaxAttempts(1);
        var job = jobService.createJobRef(context, jobForm);
        return InspirationAdminBatchJobVO.builder().action("import_opml").accepted(true).jobId(job.jobId())
                .jobStatus(job.status()).commandId(command.commandId()).matchedCount(selected.size())
                .message("渠道导入已提交").build();
    }

    public InspirationOpmlPreviewSnapshot requireImport(String token, Long operatorUserId) {
        if (token == null || !token.startsWith("admin")) throw new BusinessException(Code.INSP_PREVIEW_EXPIRED);
        return previewCache.require(BasicConstant.SYSTEM_WORKSPACE_ID, operatorUserId, token);
    }

    private void requirePublicUrl(String url) {
        try {
            String normalized = identityService.canonicalSourceUrl(url);
            URI uri = URI.create(normalized);
            if (!Set.of("http", "https", "rsshub").contains(uri.getScheme()) || uri.getHost() == null || scopePolicy.requiresWorkspaceScope(normalized)) {
                throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException exception) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "系统渠道需要公开的 HTTP/HTTPS 或 rsshub:// 地址，不能包含私有凭据");
        }
    }
}
