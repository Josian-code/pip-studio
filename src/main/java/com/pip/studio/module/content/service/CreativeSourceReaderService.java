package com.pip.studio.module.content.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreativeSourceScopeEnum;
import com.pip.studio.common.enums.CreativeSourceWarningEnum;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.model.dto.CreativeSourceEvidenceDTO;
import com.pip.studio.module.content.model.dto.CreativeSourceInputDTO;
import com.pip.studio.module.content.model.dto.LegacyContentSnapshotDTO;
import com.pip.studio.module.external.webpage.client.CreationWebpageClient;
import com.pip.studio.module.inspiration.service.content.OriginalContentFetchService;
import com.pip.studio.module.material.model.dto.MaterialSourceContentDTO;
import com.pip.studio.module.material.service.MaterialCreationReferenceService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** 统一读取四类引用，只产出可核实证据；模型理解、复刻分析和发送不在此处执行。 */
@Service
@RequiredArgsConstructor
public class CreativeSourceReaderService {
    /** 读取语义版本；改变范围、截断、解析或媒体快照含义时必须升级。 */
    public static final String READER_VERSION = "creation-source-reader-v1";
    /** 仅含已审阅历史正文来源的新读取语义。 */
    public static final String LEGACY_READER_VERSION = "creation-source-reader-v2";
    /** 新任务保留实际文本段落偏移，历史任务仍使用原一段证据。 */
    public static final String LOCATED_READER_VERSION = "creation-source-reader-v3";
    /** 新任务先尝试灵感原文，读取失败继续保留已知摘要或标题。 */
    public static final String FETCHING_READER_VERSION = "creation-source-reader-v4";

    /** 当前或历史读取版本是否保留真实段落偏移；用于原快照兼容校验。 */
    public static boolean hasLocatedFragments(String version) {
        return LOCATED_READER_VERSION.equals(version) || FETCHING_READER_VERSION.equals(version);
    }
    /** 来源文本片段上限；达到上限后余下文字留在最后一段，不丢弃已读内容。 */
    private static final int MAX_FRAGMENTS = 200;
    /** 仅切分纯文本换行，不将偏移解释成原文件页码或媒体时间码。 */
    private static final java.util.regex.Pattern LINE_BREAK = java.util.regex.Pattern.compile("\\R");
    /** 每条来源最多保留的 UTF-16 字符数；不截断代理对。 */
    private static final int MAX_TEXT_CHARS = 20_000;
    /** 来源标题的展示/持久化字符上限。 */
    private static final int MAX_TITLE_CHARS = 512;
    /** 原始类型或 MIME 描述字符上限。 */
    private static final int MAX_TYPE_CHARS = 64;
    /** 归因地址上限；超限不截出一个看似真实的 URL。 */
    private static final int MAX_URL_CHARS = 2048;
    /** 可降级为单条不可读证据的错误，不包含权限失败或数据库错误。 */
    private static final Set<Integer> READ_FAILURES = Set.of(Code.OBJECT_STORAGE_READ_FAILED.getCode(),
            Code.MATERIAL_SOURCE_UNSUPPORTED.getCode(), Code.CREATIVE_SOURCE_LIMIT_EXCEEDED.getCode(),
            Code.WEBPAGE_FETCH_FAILED.getCode(), Code.WEBPAGE_SOURCE_BLOCKED.getCode(), Code.WEBPAGE_SOURCE_TOO_LARGE.getCode());
    private final MaterialCreationReferenceService materialService;
    private final OriginalContentFetchService inspirationService;
    private final CreationWebpageClient webpageClient;
    private final LegacyContentMigrationService legacyMigrationService;

    /**
     * 在后台且事务外读取一条规范引用；权限失败中止任务，读取失败留下明确缺口。
     *
     * @param context 当前明确空间和操作者，来源 Owner 各自复查权限
     * @param source 由草稿 Owner 规范化并保存的来源
     * @param ordinal 有序来源序号
     * @return 有限文字或图片引用，不按来源类型限制生成形式
     */
    @Transactional(propagation = Propagation.NEVER)
    public CreativeSourceEvidenceDTO read(WorkspaceRequestContext context, CreativeSourceInputDTO source, int ordinal) {
        return read(context, source, ordinal, READER_VERSION);
    }

    /** 根据原 Job 冻结的版本读取来源，不把存量 v1 任务升级成 v2。 */
    @Transactional(propagation = Propagation.NEVER)
    public CreativeSourceEvidenceDTO read(WorkspaceRequestContext context, CreativeSourceInputDTO source,
            int ordinal, String readerVersion) {
        return read(context, source, ordinal, readerVersion, false);
    }

    /**
     * 根据冻结的本次条件读取来源；转写必须由用户在 Brief 中显式请求。
     *
     * @param context 当前空间及操作者
     * @param source 已由 Brief Owner 规范化的来源引用
     * @param ordinal 来源顺序
     * @param readerVersion 原 Job 冻结的读取语义版本
     * @param requestTranscript 是否请求音视频转写
     * @return 有界来源证据
     */
    @Transactional(propagation = Propagation.NEVER)
    public CreativeSourceEvidenceDTO read(WorkspaceRequestContext context, CreativeSourceInputDTO source,
            int ordinal, String readerVersion, boolean requestTranscript) {
        if (!READER_VERSION.equals(readerVersion) && !LEGACY_READER_VERSION.equals(readerVersion)
                && !hasLocatedFragments(readerVersion)) {
            throw new BusinessException(Code.CREATIVE_SOURCE_INVALID);
        }
        try {
            var result = switch (source.kind()) {
                case TEXT -> evidence(source, ordinal, "", "", "text/plain", CreativeSourceScopeEnum.USER_TEXT,
                        source.text(), DigestUtil.sha256Hex(source.text()), null, List.of());
                case MATERIAL -> material(context, source, ordinal, requestTranscript);
                case INSPIRATION -> inspiration(context, source, ordinal, FETCHING_READER_VERSION.equals(readerVersion));
                case LINK -> webpage(source, ordinal);
                case LEGACY_CONTENT -> {
                    if (!LEGACY_READER_VERSION.equals(readerVersion) && !hasLocatedFragments(readerVersion)) {
                        throw new BusinessException(Code.CREATIVE_SOURCE_INVALID);
                    }
                    yield legacy(context, source, ordinal);
                }
            };
            return hasLocatedFragments(readerVersion) ? located(result) : result;
        } catch (BusinessException exception) {
            if (!READ_FAILURES.contains(exception.getCodeInt())) {
                throw exception;
            }
            CreativeSourceWarningEnum warning = exception.getCodeInt() == Code.WEBPAGE_SOURCE_BLOCKED.getCode()
                    ? CreativeSourceWarningEnum.URL_BLOCKED
                    : exception.getCodeInt() == Code.MATERIAL_SOURCE_UNSUPPORTED.getCode()
                        ? CreativeSourceWarningEnum.UNSUPPORTED_FORMAT
                        : exception.getCodeInt() == Code.CREATIVE_SOURCE_LIMIT_EXCEEDED.getCode()
                            || exception.getCodeInt() == Code.WEBPAGE_SOURCE_TOO_LARGE.getCode()
                            ? CreativeSourceWarningEnum.TOO_LARGE : CreativeSourceWarningEnum.UNREADABLE;
            return evidence(source, ordinal, "", source.url(), "", CreativeSourceScopeEnum.UNAVAILABLE,
                    "", "", null, List.of(warning));
        }
    }

    private CreativeSourceEvidenceDTO located(CreativeSourceEvidenceDTO source) {
        if (source.fragments().isEmpty()) return source;
        String text = source.fragments().getFirst().text();
        var fragments = new ArrayList<CreativeSourceEvidenceDTO.TextFragment>();
        var breaks = LINE_BREAK.matcher(text);
        int start = 0;
        while (breaks.find() && fragments.size() < MAX_FRAGMENTS - 1) {
            if (!text.substring(start, breaks.start()).isBlank()) {
                fragments.add(new CreativeSourceEvidenceDTO.TextFragment(start, breaks.start(),
                        text.substring(start, breaks.start())));
            }
            start = breaks.end();
        }
        if (!text.substring(start).isBlank()) {
            fragments.add(new CreativeSourceEvidenceDTO.TextFragment(start, text.length(), text.substring(start)));
        }
        return new CreativeSourceEvidenceDTO(source.ordinal(), source.input(), source.title(), source.sourceUrl(),
                source.sourceType(), source.readableScope(), List.copyOf(fragments), source.material(),
                source.warnings(), source.contentHash(), source.observedAt(), source.adoptedDirection());
    }

    private CreativeSourceEvidenceDTO legacy(WorkspaceRequestContext context, CreativeSourceInputDTO source, int ordinal) {
        var ref = source.legacyContent();
        LegacyContentSnapshotDTO old = legacyMigrationService.preview(context, ref.contentItemId(), ref.bodyId());
        if (!ref.sourceHash().equals(old.sourceHash())) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        }
        String body = old.markdown() != null && !old.markdown().isBlank()
                ? old.markdown() : Jsoup.parse(old.html() == null ? "" : old.html()).text();
        String text = String.join("\n\n", java.util.stream.Stream.of(old.title(), old.summary(),
                old.contentType() == CreationContentTypeEnum.IMAGE ? old.caption() : body)
                .filter(value -> value != null && !value.isBlank()).toList());
        var warnings = new ArrayList<>(List.of(CreativeSourceWarningEnum.RIGHTS_UNVERIFIED));
        if (old.contentType() == CreationContentTypeEnum.IMAGE) {
            warnings.add(CreativeSourceWarningEnum.VISUAL_NOT_INTERPRETED);
        }
        if (old.images() != null && !old.images().isEmpty() || old.cover() != null) {
            warnings.add(CreativeSourceWarningEnum.MEDIA_NOT_READ);
        }
        return evidence(source, ordinal, old.title(), "", old.contentFormat(),
                text.isBlank() ? CreativeSourceScopeEnum.UNAVAILABLE : CreativeSourceScopeEnum.EXTRACTED_TEXT,
                text, old.sourceHash(), null, warnings);
    }

    private CreativeSourceEvidenceDTO material(WorkspaceRequestContext context, CreativeSourceInputDTO source,
            int ordinal, boolean requestTranscript) {
        var content = materialService.capture(context, source.materialAssetId(), source.materialStorageKey(),
                true, requestTranscript);
        var warnings = new ArrayList<>(List.of(CreativeSourceWarningEnum.RIGHTS_UNVERIFIED));
        if (content.scope() == CreativeSourceScopeEnum.MEDIA_REFERENCE) {
            warnings.add(CreativeSourceWarningEnum.VISUAL_NOT_INTERPRETED);
        }
        // 正文只在 fragments 保存一次；元数据不重复保存整份上传文字。
        var metadata = new MaterialSourceContentDTO(content.assetId(), content.assetVersion(), content.originalStorageKey(),
                content.storageKey(), content.fileName(), content.contentType(), content.sizeBytes(), content.checksum(),
                content.scope(), "", content.widthPx(), content.heightPx());
        return evidence(source, ordinal, content.fileName(), "", content.contentType(), content.scope(), content.text(),
                content.checksum(), metadata, warnings);
    }

    private CreativeSourceEvidenceDTO inspiration(WorkspaceRequestContext context, CreativeSourceInputDTO source, int ordinal, boolean fetchOriginal) {
        var content = inspirationService.creationContent(context, source.hotspotItemId(), source.channelItemId());
        String type = content.reference().inspirationType();
        boolean media = type != null && Set.of("image", "audio", "video").contains(type);
        if (fetchOriginal && !media && content.scope() != CreativeSourceScopeEnum.EXTRACTED_TEXT
                && content.sourceUrl() != null && !content.sourceUrl().isBlank()) {
            try {
                var fetched = webpage(source, ordinal, content.sourceUrl());
                if (fetched.readableScope() == CreativeSourceScopeEnum.EXTRACTED_TEXT) return fetched;
            } catch (BusinessException exception) {
                if (!READ_FAILURES.contains(exception.getCodeInt())) throw exception;
                // 外站拒绝或超时时保留已有摘要，不能让可见灵感变成不可用资料。
            }
        }
        var warnings = new ArrayList<>(List.of(CreativeSourceWarningEnum.COMPLETENESS_UNVERIFIED,
                CreativeSourceWarningEnum.RIGHTS_UNVERIFIED));
        if (content.truncated()) {
            warnings.add(CreativeSourceWarningEnum.EXCERPT_ONLY);
        }
        if (content.bodyUnavailable()) {
            warnings.add(CreativeSourceWarningEnum.UNREADABLE);
        }
        if (media) {
            warnings.add(CreativeSourceWarningEnum.MEDIA_NOT_READ);
        }
        return evidence(source, ordinal, content.reference().title(), content.sourceUrl(), type, content.scope(),
                content.text(), DigestUtil.sha256Hex(content.text()), null, warnings);
    }

    private CreativeSourceEvidenceDTO webpage(CreativeSourceInputDTO source, int ordinal) {
        return webpage(source, ordinal, source.url());
    }

    private CreativeSourceEvidenceDTO webpage(CreativeSourceInputDTO source, int ordinal, String url) {
        var response = webpageClient.fetch(url);
        String title = "";
        String text = response.content();
        if (!"text/plain".equals(response.contentType())) {
            var document = Jsoup.parse(text, response.finalUrl());
            document.select("script,style,nav,footer,header,aside,noscript,iframe,object,embed,form,template").remove();
            title = document.title();
            Element container;
            if ("mp.weixin.qq.com".equalsIgnoreCase(URI.create(response.finalUrl()).getHost())) {
                container = document.selectFirst("#js_content, .rich_media_content");
                var heading = document.selectFirst("#activity-name, .rich_media_title");
                if (heading != null) {
                    title = heading.text();
                }
            } else {
                container = document.select("article,main,[role=main],.article,.content,#content").stream()
                        .max(java.util.Comparator.comparingInt(element -> element.text().length())).orElse(null);
            }
            // 找不到正文容器时不把登录墙、导航或整页壳误当原文，只返回标题范围。
            text = container == null ? "" : container.wholeText().strip();
        }
        var scope = text.isBlank() ? CreativeSourceScopeEnum.TITLE : CreativeSourceScopeEnum.EXTRACTED_TEXT;
        return evidence(source, ordinal, title, response.finalUrl(), response.contentType(), scope,
                text.isBlank() ? title : text, response.checksum(), null,
                List.of(CreativeSourceWarningEnum.COMPLETENESS_UNVERIFIED, CreativeSourceWarningEnum.RIGHTS_UNVERIFIED));
    }

    private CreativeSourceEvidenceDTO evidence(CreativeSourceInputDTO source, int ordinal, String title, String url,
            String sourceType, CreativeSourceScopeEnum scope, String text, String contentHash,
            MaterialSourceContentDTO material, List<CreativeSourceWarningEnum> initialWarnings) {
        var warnings = new ArrayList<>(initialWarnings);
        String value = text == null ? "" : text;
        String excerpt = clip(value, MAX_TEXT_CHARS);
        if (excerpt.length() < value.length()) {
            warnings.add(CreativeSourceWarningEnum.EXCERPT_ONLY);
        }
        if (excerpt.isBlank() && scope != CreativeSourceScopeEnum.MEDIA_REFERENCE) {
            scope = CreativeSourceScopeEnum.UNAVAILABLE;
            warnings.add(CreativeSourceWarningEnum.EMPTY);
        }
        return new CreativeSourceEvidenceDTO(ordinal, source, clip(title, MAX_TITLE_CHARS), attributionUrl(url),
                clip(sourceType, MAX_TYPE_CHARS), scope, excerpt.isBlank() ? List.of()
                    : List.of(new CreativeSourceEvidenceDTO.TextFragment(0, excerpt.length(), excerpt)),
                material, warnings.stream().distinct().toList(), contentHash, Instant.now().toString(), null);
    }

    private String attributionUrl(String value) {
        try {
            if (value == null || value.length() > MAX_URL_CHARS) {
                return "";
            }
            URI uri = URI.create(value);
            return uri.getHost() != null && uri.getUserInfo() == null
                    && Set.of("https", "http").contains(uri.getScheme()) ? value : "";
        } catch (IllegalArgumentException exception) {
            return "";
        }
    }

    private String clip(String value, int maximum) {
        String text = value == null ? "" : value;
        int end = Math.min(text.length(), maximum);
        if (end < text.length() && end > 0 && Character.isHighSurrogate(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(0, end);
    }
}
