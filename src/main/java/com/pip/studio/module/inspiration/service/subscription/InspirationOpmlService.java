package com.pip.studio.module.inspiration.service.subscription;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.HotspotJobTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.model.form.JobCreateForm;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.model.dto.InspirationOpmlPreviewEntry;
import com.pip.studio.module.inspiration.model.dto.InspirationOpmlPreviewSnapshot;
import com.pip.studio.module.inspiration.model.form.InspirationOpmlImportForm;
import com.pip.studio.module.inspiration.model.vo.InspirationOpmlImportVO;
import com.pip.studio.module.inspiration.model.vo.InspirationOpmlPreviewItemVO;
import com.pip.studio.module.inspiration.model.vo.InspirationOpmlPreviewVO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotIdentityService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamReader;
import java.io.InputStream;
import java.net.URI;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * OPML 安全预览和异步导入提交服务。
 */
@Service
@RequiredArgsConstructor
public class InspirationOpmlService {

    private static final long MAX_FILE_BYTES = 5L * 1024L * 1024L;
    private static final int MAX_FEED_COUNT = 5_000;
    private static final int MAX_OUTLINE_COUNT = 10_000;
    private static final int MAX_OUTLINE_DEPTH = 16;
    private static final int MAX_ATTRIBUTE_COUNT = 32;
    private static final int MAX_ATTRIBUTE_LENGTH = 4_096;
    private static final Set<String> TYPES = Set.of("article", "social", "image", "audio", "video");

    private final TbInspirationChannelMapper channelMapper;
    private final HotspotIdentityService identityService;
    private final InspirationOpmlPreviewCacheService cacheService;
    private final JobService jobService;
    private final WorkspaceService workspaceService;
    private final InspirationSubscriptionSourceScopePolicy sourceScopePolicy;

    /**
     * 安全解析 OPML/XML，保留目录层级并完成本地重复和已有频道识别。
     */
    public InspirationOpmlPreviewVO preview(
            WorkspaceRequestContext context,
            MultipartFile file
    ) {
        WorkspaceRequestContext safeContext = requireContext(context);
        if (file == null
                || file.isEmpty()
                || file.getSize() <= 0L
                || file.getSize() > MAX_FILE_BYTES) {
            throw new BusinessException(Code.INSPIRATION_OPML_INVALID, "请选择不超过 5 MB 的 OPML 或 XML 文件");
        }
        List<ParsedEntry> parsed = parse(file);
        if (parsed.isEmpty()) {
            throw new BusinessException(Code.INSPIRATION_OPML_INVALID, "OPML 中没有可导入的 Feed 地址");
        }
        Map<String, Long> existingChannels = existingChannels(safeContext, parsed);
        Set<String> uniqueUrls = new HashSet<>();
        int duplicates = 0;
        int existing = 0;
        List<InspirationOpmlPreviewEntry> entries = new ArrayList<>();
        for (int index = 0; index < parsed.size(); index++) {
            ParsedEntry item = parsed.get(index);
            boolean duplicate = !uniqueUrls.add(item.feedUrl());
            Long existingChannelId = existingChannels.get(scopeKey(item));
            String status = duplicate ? "duplicate" : existingChannelId == null ? "ready" : "existing";
            if (duplicate) {
                duplicates++;
            } else if (existingChannelId != null) {
                existing++;
            }
            entries.add(new InspirationOpmlPreviewEntry(
                    identityService.sha256(item.feedUrl() + "\n" + index),
                    item.folderPath(),
                    item.title(),
                    item.feedUrl(),
                    item.homeUrl(),
                    status,
                    existingChannelId
            ));
        }
        String token = UUID.randomUUID().toString().replace("-", "");
        InspirationOpmlPreviewSnapshot snapshot = new InspirationOpmlPreviewSnapshot(
                safeContext.getWorkspaceId(),
                safeContext.getOperatorUserId(),
                token,
                entries
        );
        cacheService.save(snapshot);
        return InspirationOpmlPreviewVO.builder()
                .previewToken(token)
                .totalCount(entries.size())
                .importableCount(entries.size() - duplicates)
                .duplicateCount(duplicates)
                .existingCount(existing)
                .expiresInSeconds((int) InspirationOpmlPreviewCacheService.TTL.toSeconds())
                .items(entries.stream().map(this::toVO).toList())
                .build();
    }

    /**
     * 校验预览选择并提交 OPML 异步导入 Job。
     */
    public InspirationOpmlImportVO submitImport(
            WorkspaceRequestContext context,
            InspirationOpmlImportForm form
    ) {
        WorkspaceRequestContext safeContext = requireContext(context);
        String token = clean(form == null ? "" : form.getPreviewToken());
        String type = clean(form == null ? "" : form.getInspirationType()).toLowerCase(Locale.ROOT);
        if (!TYPES.contains(type)) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        InspirationOpmlPreviewSnapshot snapshot = cacheService.require(
                safeContext.getWorkspaceId(),
                safeContext.getOperatorUserId(),
                token
        );
        cacheService.retainForImport(snapshot);
        Set<String> available = snapshot.items().stream()
                .filter(item -> !"duplicate".equals(item.status()))
                .map(InspirationOpmlPreviewEntry::itemKey)
                .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        List<String> selected = form == null || form.getSelectedKeys() == null
                ? List.of()
                : form.getSelectedKeys().stream().map(this::clean).filter(value -> !value.isBlank()).distinct().toList();
        if (!selected.isEmpty() && !available.containsAll(selected)) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        List<String> effectiveSelected = selected.isEmpty() ? List.copyOf(available) : selected;
        if (effectiveSelected.isEmpty() || effectiveSelected.size() > MAX_FEED_COUNT) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        ObjectNode input = JsonPayloads.objectNode();
        input.put("action", "importOpmlSubscriptions");
        input.put("workspace_id", safeContext.getWorkspaceId());
        input.put("user_id", safeContext.getOperatorUserId());
        input.put("preview_token", token);
        input.put("inspiration_type", type);
        ArrayNode selectedKeys = input.putArray("selected_keys");
        effectiveSelected.forEach(selectedKeys::add);

        JobCreateForm request = new JobCreateForm();
        request.setWorkspaceId(safeContext.getWorkspaceId());
        request.setJobKey("opml-import:"
                + safeContext.getWorkspaceId()
                + ":"
                + safeContext.getOperatorUserId()
                + ":"
                + token
                + ":"
                + identityService.sha256(type + effectiveSelected).substring(0, 12));
        request.setJobType(HotspotJobTypeEnum.OPML_IMPORT.getValue());
        request.setInputJson(JsonPayloads.toJsonString(input));
        request.setMessage("OPML 导入任务已提交");
        request.setTimeoutSeconds(1800);
        request.setMaxAttempts(1);
        JobRefDTO job = jobService.createJobRef(safeContext, request);
        return InspirationOpmlImportVO.builder()
                .jobId(job == null ? null : job.jobId())
                .workspaceId(safeContext.getWorkspaceId())
                .status(job == null ? "failed" : job.status())
                .selectedCount(effectiveSelected.size())
                .message(job == null ? "OPML 导入任务提交失败" : "已提交导入，将分批激活订阅")
                .build();
    }

    private List<ParsedEntry> parse(MultipartFile file) {
        XMLInputFactory factory = XMLInputFactory.newFactory();
        setProperty(factory, XMLInputFactory.SUPPORT_DTD, false);
        setProperty(factory, "javax.xml.stream.isSupportingExternalEntities", false);
        setProperty(factory, XMLInputFactory.IS_REPLACING_ENTITY_REFERENCES, false);
        List<ParsedEntry> result = new ArrayList<>();
        Deque<String> folders = new ArrayDeque<>();
        Deque<Boolean> outlineFolders = new ArrayDeque<>();
        try (InputStream input = file.getInputStream()) {
            XMLStreamReader reader = factory.createXMLStreamReader(input);
            boolean opmlRootSeen = false;
            boolean bodySeen = false;
            int elementDepth = 0;
            int outlineDepth = 0;
            int outlineCount = 0;
            while (reader.hasNext()) {
                int event = reader.next();
                if (event == XMLStreamConstants.DTD) {
                    throw new BusinessException(Code.INSPIRATION_OPML_INVALID, "OPML 不允许包含 DTD");
                }
                if (event == XMLStreamConstants.START_ELEMENT) {
                    elementDepth++;
                    String localName = reader.getLocalName();
                    if (elementDepth == 1) {
                        if (!"opml".equalsIgnoreCase(localName)) {
                            throw new BusinessException(
                                    Code.INSPIRATION_OPML_INVALID,
                                    "XML 根节点必须是 opml"
                            );
                        }
                        opmlRootSeen = true;
                    }
                    if ("body".equalsIgnoreCase(localName)) {
                        bodySeen = true;
                    }
                    if ("outline".equalsIgnoreCase(localName)) {
                        outlineCount++;
                        outlineDepth++;
                        if (outlineCount > MAX_OUTLINE_COUNT || outlineDepth > MAX_OUTLINE_DEPTH) {
                            throw new BusinessException(
                                    Code.INSPIRATION_OPML_INVALID,
                                    "OPML 节点数量或目录深度超过限制"
                            );
                        }
                        validateAttributes(reader);
                        String xmlUrl = attribute(reader, "xmlUrl");
                        String title = firstNotBlank(attribute(reader, "title"), attribute(reader, "text"));
                        if (!xmlUrl.isBlank()) {
                            ParsedEntry item = normalizeEntry(
                                    String.join(" / ", folders),
                                    title,
                                    xmlUrl,
                                    attribute(reader, "htmlUrl")
                            );
                            if (item != null) {
                                result.add(item);
                                if (result.size() > MAX_FEED_COUNT) {
                                    throw new BusinessException(
                                            Code.INSPIRATION_OPML_INVALID,
                                            "单个 OPML 最多包含 5000 个 Feed"
                                    );
                                }
                            }
                            outlineFolders.push(false);
                        } else if (!title.isBlank()) {
                            folders.addLast(title);
                            outlineFolders.push(true);
                        } else {
                            outlineFolders.push(false);
                        }
                    }
                } else if (event == XMLStreamConstants.END_ELEMENT) {
                    if ("outline".equalsIgnoreCase(reader.getLocalName())) {
                        if (!outlineFolders.isEmpty() && outlineFolders.pop() && !folders.isEmpty()) {
                            folders.removeLast();
                        }
                        outlineDepth = Math.max(0, outlineDepth - 1);
                    }
                    elementDepth = Math.max(0, elementDepth - 1);
                }
            }
            reader.close();
            if (!opmlRootSeen || !bodySeen) {
                throw new BusinessException(Code.INSPIRATION_OPML_INVALID, "OPML 缺少标准 body 结构");
            }
            return result;
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(Code.INSPIRATION_OPML_INVALID, "OPML XML 解析失败", ex);
        }
    }

    private ParsedEntry normalizeEntry(String folderPath, String title, String feedUrl, String homeUrl) {
        String normalizedFeedUrl = publicUrl(feedUrl);
        if (normalizedFeedUrl.isBlank()) {
            return null;
        }
        URI uri = URI.create(normalizedFeedUrl);
        String safeTitle = clean(title);
        if (safeTitle.isBlank()) {
            safeTitle = uri.getHost();
        }
        if (safeTitle.length() > 255) {
            safeTitle = safeTitle.substring(0, 255);
        }
        String normalizedHomeUrl = publicUrl(homeUrl);
        if (normalizedHomeUrl.isBlank()) {
            normalizedHomeUrl = uri.getScheme() + "://" + uri.getAuthority();
        }
        return new ParsedEntry(
                clean(folderPath),
                safeTitle,
                normalizedFeedUrl,
                normalizedHomeUrl,
                identityService.sha256(normalizedFeedUrl),
                sourceScopePolicy.requiresWorkspaceScope(normalizedFeedUrl)
        );
    }

    private Map<String, Long> existingChannels(
            WorkspaceRequestContext context,
            List<ParsedEntry> items
    ) {
        Map<String, Long> result = new HashMap<>();
        List<String> publicHashes = items.stream()
                .filter(item -> !item.workspacePrivate())
                .map(ParsedEntry::sourceUrlHash)
                .distinct()
                .toList();
        if (!publicHashes.isEmpty()) {
            channelMapper.selectList(
                            existingChannelQuery("system", null, publicHashes)
                    )
                    .forEach(channel -> result.put(
                            scopeKey(false, channel.getSourceUrlHash()),
                            channel.getId()
                    ));
        }
        List<String> workspaceHashes = items.stream()
                .filter(ParsedEntry::workspacePrivate)
                .map(ParsedEntry::sourceUrlHash)
                .distinct()
                .toList();
        if (!workspaceHashes.isEmpty()) {
            channelMapper.selectList(
                            existingChannelQuery(
                                    "workspace",
                                    context.getWorkspaceId(),
                                    workspaceHashes
                            )
                    )
                    .forEach(channel -> result.put(
                            scopeKey(true, channel.getSourceUrlHash()),
                            channel.getId()
                    ));
        }
        return result;
    }

    private LambdaQueryWrapper<TbInspirationChannel> existingChannelQuery(
            String sourceScope,
            Long workspaceId,
            List<String> hashes
    ) {
        return new LambdaQueryWrapper<TbInspirationChannel>()
                .eq(TbInspirationChannel::getSourceScope, sourceScope)
                .eq(workspaceId != null, TbInspirationChannel::getWorkspaceId, workspaceId)
                .eq(TbInspirationChannel::getSourceKind, "rss")
                .eq(TbInspirationChannel::getSubscriptionEnabled, true)
                .eq(TbInspirationChannel::getEntryType, "executable_channel")
                .in(TbInspirationChannel::getSourceUrlHash, hashes);
    }

    private String scopeKey(ParsedEntry item) {
        return scopeKey(item.workspacePrivate(), item.sourceUrlHash());
    }

    private String scopeKey(boolean workspacePrivate, String sourceUrlHash) {
        return (workspacePrivate ? "workspace:" : "system:") + sourceUrlHash;
    }

    private InspirationOpmlPreviewItemVO toVO(InspirationOpmlPreviewEntry item) {
        return InspirationOpmlPreviewItemVO.builder()
                .itemKey(item.itemKey())
                .folderPath(item.folderPath())
                .title(item.title())
                .feedUrl(item.feedUrl())
                .homeUrl(item.homeUrl())
                .status(item.status())
                .existingChannelId(item.existingChannelId())
                .build();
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

    private String publicUrl(String value) {
        String text = clean(value);
        if (text.isBlank()) {
            return "";
        }
        try {
            String normalized = identityService.canonicalUrl(text);
            URI uri = URI.create(normalized);
            String scheme = clean(uri.getScheme()).toLowerCase(Locale.ROOT);
            if (!Set.of("http", "https").contains(scheme) || clean(uri.getHost()).isBlank()) {
                return "";
            }
            return normalized;
        } catch (Exception ignored) {
            return "";
        }
    }

    private String attribute(XMLStreamReader reader, String name) {
        for (int index = 0; index < reader.getAttributeCount(); index++) {
            if (name.equalsIgnoreCase(reader.getAttributeLocalName(index))) {
                return clean(reader.getAttributeValue(index));
            }
        }
        return "";
    }

    private void validateAttributes(XMLStreamReader reader) {
        if (reader.getAttributeCount() > MAX_ATTRIBUTE_COUNT) {
            throw new BusinessException(Code.INSPIRATION_OPML_INVALID, "OPML 节点属性数量超过限制");
        }
        for (int index = 0; index < reader.getAttributeCount(); index++) {
            String value = reader.getAttributeValue(index);
            if (value != null && value.length() > MAX_ATTRIBUTE_LENGTH) {
                throw new BusinessException(Code.INSPIRATION_OPML_INVALID, "OPML 节点属性长度超过限制");
            }
        }
    }

    private void setProperty(XMLInputFactory factory, String name, Object value) {
        try {
            factory.setProperty(name, value);
        } catch (IllegalArgumentException ignored) {
            // 不支持的实现属性继续由 DTD 事件拒绝兜底。
        }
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

    private record ParsedEntry(
            String folderPath,
            String title,
            String feedUrl,
            String homeUrl,
            String sourceUrlHash,
            boolean workspacePrivate
    ) {
    }
}
