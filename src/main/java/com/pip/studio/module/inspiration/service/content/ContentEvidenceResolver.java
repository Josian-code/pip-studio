package com.pip.studio.module.inspiration.service.content;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.HotspotTextSanitizer;
import com.pip.studio.module.inspiration.entity.TbHotspotItem;
import com.pip.studio.module.inspiration.entity.TbInspirationChannelItem;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelItemMapper;
import com.pip.studio.module.inspiration.model.dto.EvidenceContext;
import com.pip.studio.module.inspiration.model.dto.HotspotSourceContext;
import com.pip.studio.module.inspiration.service.hotspot.HotspotSourceContextQueryService;
import com.pip.studio.module.material.service.ObjectStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;

/**
 * 为热点理解选择 Feed 正文、网页抽取正文或显式降级证据。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ContentEvidenceResolver {

    private static final long MAX_STORED_CONTENT_BYTES = 512L * 1024L;
    private static final int MIN_USEFUL_TEXT_LENGTH = 240;
    private static final int MAX_MODEL_EVIDENCE_CHARS = 48_000;

    private final TbInspirationChannelItemMapper channelItemMapper;
    private final HotspotSourceContextQueryService sourceContextQueryService;
    private final ObjectStorageService objectStorageService;
    private final OriginalContentFetchService originalContentFetchService;

    /**
     * 解析热点主来源证据；正文不足时按需补齐，失败后保留标题和摘要降级。
     */
    public EvidenceContext resolve(TbHotspotItem hotspot) {
        HotspotSourceContext sourceContext = sourceContextQueryService.findPrimarySource(hotspot);
        Long channelItemId = sourceContext.channelItemId();
        TbInspirationChannelItem item = channelItemId == null ? null : channelItemMapper.selectById(channelItemId);
        String content = content(item);
        if (!isUseful(content) && item != null && !sourceUrl(item).isBlank()) {
            try {
                originalContentFetchService.fetchNow(item.getId());
                item = channelItemMapper.selectById(item.getId());
                content = content(item);
            } catch (Exception ex) {
                log.info("热点拓展原文补齐失败，降级为标题和摘要，hotspotId={}, channelItemId={}, reason={}",
                        hotspot == null ? null : hotspot.getId(),
                        channelItemId,
                        clean(ex.getMessage()));
            }
        }
        JsonNode evidence = contentEvidence(item == null ? "{}" : item.getMetaJson());
        boolean complete = isUseful(content);
        String summary = firstNotBlank(
                item == null ? "" : item.getSummary(),
                hotspot == null ? "" : hotspot.getSummary()
        );
        String status = firstNotBlank(JsonPayloads.textField(evidence, "status"), complete ? "ready" : "partial");
        String degradationReason = complete ? "" : switch (status) {
            case "blocked" -> "source_blocked";
            case "failed" -> "content_fetch_failed";
            default -> "content_insufficient";
        };
        return new EvidenceContext(
                channelItemId,
                hotspot == null ? null : hotspot.getId(),
                firstNotBlank(item == null ? "" : item.getTitle(), hotspot == null ? "" : hotspot.getTitle()),
                summary,
                firstNotBlank(sourceUrl(item), sourceContext.canonicalUrl(), sourceContext.sourceUrl()),
                firstNotBlank(JsonPayloads.textField(evidence, "source"), complete ? "feed-content" : "title-summary"),
                limit(content, MAX_MODEL_EVIDENCE_CHARS),
                firstNotBlank(
                        JsonPayloads.textField(evidence, "contentFingerprint"),
                        item == null ? "" : item.getContentFingerprint()
                ),
                firstDateTime(
                        parseDateTime(JsonPayloads.textField(evidence, "fetchedTime")),
                        item == null ? null : item.getSourceUpdatedTime(),
                        item == null ? null : item.getLastSeenTime()
                ),
                JsonPayloads.textField(evidence, "extractor"),
                JsonPayloads.textField(evidence, "extractorVersion"),
                decimal(evidence == null ? null : evidence.get("quality"), complete ? BigDecimal.ONE : BigDecimal.ZERO),
                item == null ? "" : clean(item.getAuthor()),
                item == null ? sourceContext.publishedTime() : item.getPublishedTime(),
                firstNotBlank(item == null ? "" : item.getContentLanguage(), sourceContext.contentLanguage()),
                status,
                complete,
                !complete,
                degradationReason
        );
    }

    private String content(TbInspirationChannelItem item) {
        if (item == null) {
            return "";
        }
        String body = clean(item.getContentBody());
        if (body.isBlank() && !clean(item.getContentStorageKey()).isBlank()) {
            try {
                body = objectStorageService.readTrustedUtf8Text(item.getContentStorageKey(), MAX_STORED_CONTENT_BYTES);
            } catch (Exception ex) {
                log.warn("热点拓展读取正文对象失败，channelItemId={}", item.getId(), ex);
            }
        }
        if (body.isBlank()) {
            return "";
        }
        return "html".equals(clean(item.getContentFormat()))
                ? HotspotTextSanitizer.cleanHtmlText(body)
                : HotspotTextSanitizer.cleanText(body);
    }

    private JsonNode contentEvidence(String metaJson) {
        JsonNode root = JsonPayloads.parseJson(clean(metaJson).isBlank() ? "{}" : metaJson);
        return root == null || !root.isObject() ? null : root.path("contentEvidence");
    }

    private String sourceUrl(TbInspirationChannelItem item) {
        return item == null ? "" : firstNotBlank(item.getCanonicalUrl(), item.getSourceUrl());
    }

    private boolean isUseful(String value) {
        return clean(value).length() >= MIN_USEFUL_TEXT_LENGTH;
    }

    private BigDecimal decimal(JsonNode value, BigDecimal fallback) {
        if (value == null || value.isNull() || value.isMissingNode()) {
            return fallback;
        }
        try {
            return value.isNumber() ? value.decimalValue() : new BigDecimal(value.asText());
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private LocalDateTime parseDateTime(String value) {
        String text = clean(value);
        if (text.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(text);
        } catch (Exception ignored) {
            try {
                return OffsetDateTime.parse(text).toLocalDateTime();
            } catch (Exception ignoredAgain) {
                return null;
            }
        }
    }

    private LocalDateTime firstDateTime(LocalDateTime... values) {
        if (values != null) {
            for (LocalDateTime value : values) {
                if (value != null) {
                    return value;
                }
            }
        }
        return null;
    }

    private String firstNotBlank(String... values) {
        if (values != null) {
            for (String value : values) {
                if (!clean(value).isBlank()) {
                    return clean(value);
                }
            }
        }
        return "";
    }

    private String limit(String value, int maxLength) {
        String text = clean(value);
        return text.length() <= maxLength ? text : text.substring(0, maxLength);
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
