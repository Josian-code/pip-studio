package com.pip.studio.module.inspiration.service.hotspot;

import com.pip.studio.common.constant.BasicConstant;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationChannelItem;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchedItem;
import com.pip.studio.module.external.hotspot.HotspotMetricTextParser;
import com.pip.studio.module.material.service.ObjectStorageService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;

/**
 * 保存渠道条目正文，并协调数据库事务与对象存储对象的清理时机。
 */
@Slf4j
final class ChannelItemContentStorage {

    /** 正文直接写数据库的最大字节数。 */
    private static final int INLINE_CONTENT_MAX_BYTES = 64 * 1024;
    /** 订阅正文在对象存储中的业务场景目录。 */
    private static final String CONTENT_STORAGE_SCENE = "inspiration/subscription-content";
    private static final Set<String> CONTENT_FORMATS = Set.of("text", "html", "markdown");

    private final ObjectStorageService objectStorageService;

    ChannelItemContentStorage(ObjectStorageService objectStorageService) {
        this.objectStorageService = objectStorageService;
    }

    void persist(
            TbInspirationChannelItem item,
            TbInspirationChannel channel,
            HotspotFetchedItem row,
            boolean changed
    ) {
        String existingStorageKey = clean(item.getContentStorageKey());
        String contentBody = clean(row == null ? null : row.contentBody());
        if (contentBody.isBlank()) {
            String existingContentBody = clean(item.getContentBody());
            boolean existingContent = !existingContentBody.isBlank()
                    || !existingStorageKey.isBlank()
                    || (item.getContentSizeBytes() != null && item.getContentSizeBytes() > 0L);
            boolean staleMetricContent = !existingContentBody.isBlank()
                    && HotspotMetricTextParser.isStrictNumberMetricText(existingContentBody)
                    && existingContentBody.equals(clean(row == null ? null : row.rawHeatText()));
            if (existingContent && !staleMetricContent) {
                return;
            }
            item.setContentFormat("none");
            item.setContentBody("");
            item.setContentStorageKey(null);
            item.setContentSizeBytes(0L);
            deleteAfterCommit(existingStorageKey);
            return;
        }
        String contentFormat = normalizedContentFormat(row.contentFormat());
        byte[] bytes = contentBody.getBytes(StandardCharsets.UTF_8);
        item.setContentFormat(contentFormat);
        item.setContentSizeBytes((long) bytes.length);
        if (!changed && !existingStorageKey.isBlank()) {
            item.setContentBody("");
            return;
        }
        if (bytes.length <= INLINE_CONTENT_MAX_BYTES) {
            item.setContentBody(contentBody);
            item.setContentStorageKey(null);
            deleteAfterCommit(existingStorageKey);
            return;
        }
        if (objectStorageService == null) {
            throw new IllegalStateException("大正文持久化必须配置对象存储服务");
        }
        ObjectStorageService.StoredObject storedObject = objectStorageService.uploadBytes(
                contentWorkspaceId(channel),
                CONTENT_STORAGE_SCENE,
                contentFileName(item, contentFormat),
                contentType(contentFormat),
                bytes
        );
        if (storedObject == null || clean(storedObject.storageKey()).isBlank()) {
            throw new IllegalStateException("大正文对象存储写入失败");
        }
        item.setContentBody("");
        item.setContentStorageKey(storedObject.storageKey());
        deleteAfterRollback(storedObject.storageKey());
        if (!existingStorageKey.equals(storedObject.storageKey())) {
            deleteAfterCommit(existingStorageKey);
        }
    }

    private void deleteAfterCommit(String storageKey) {
        scheduleDelete(storageKey, true);
    }

    private void deleteAfterRollback(String storageKey) {
        scheduleDelete(storageKey, false);
    }

    private void scheduleDelete(String storageKey, boolean deleteOnCommit) {
        String safeStorageKey = clean(storageKey);
        if (safeStorageKey.isBlank() || objectStorageService == null) {
            return;
        }
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            if (deleteOnCommit) {
                deleteObject(safeStorageKey);
            }
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                boolean committed = status == TransactionSynchronization.STATUS_COMMITTED;
                if (committed == deleteOnCommit) {
                    deleteObject(safeStorageKey);
                }
            }
        });
    }

    private void deleteObject(String storageKey) {
        try {
            objectStorageService.deleteTrustedObject(storageKey);
        } catch (Exception ex) {
            log.warn("灵感正文对象清理失败，等待保留任务补偿，storageKey={}", storageKey, ex);
        }
    }

    private Long contentWorkspaceId(TbInspirationChannel channel) {
        Long workspaceId = channel != null && "workspace".equals(clean(channel.getSourceScope()))
                ? channel.getWorkspaceId()
                : null;
        return workspaceId == null ? BasicConstant.SYSTEM_WORKSPACE_ID : workspaceId;
    }

    private String contentFileName(TbInspirationChannelItem item, String contentFormat) {
        return defaultText(item.getChannelItemKey(), String.valueOf(item.getId()))
                + switch (contentFormat) {
                    case "html" -> ".html";
                    case "markdown" -> ".md";
                    default -> ".txt";
                };
    }

    private String contentType(String contentFormat) {
        return switch (contentFormat) {
            case "html" -> "text/html; charset=utf-8";
            case "markdown" -> "text/markdown; charset=utf-8";
            default -> "text/plain; charset=utf-8";
        };
    }

    private String normalizedContentFormat(String value) {
        String format = clean(value).toLowerCase(Locale.ROOT);
        return CONTENT_FORMATS.contains(format) ? format : "text";
    }

    private String defaultText(String value, String fallback) {
        String text = clean(value);
        return text.isBlank() ? fallback : text;
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
