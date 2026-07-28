package com.pip.studio.module.material.service;

import com.pip.studio.module.material.service.ObjectStorageService.StoredObject;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 媒体存储服务，负责媒体字节和对象存储公开地址的转换。
 */
@Service
@RequiredArgsConstructor
public class MediaStorageService {

    private final ObjectStorageService objectStorageService;

    /**
     * 按字节内容存储媒体并返回对象存储公开地址。
     *
     * @param workspaceId  工作空间 ID
     * @param category     媒体分类
     * @param fileName     安全文件名
     * @param bytes        媒体字节内容
     * @param contentType  内容类型
     * @return 媒体存储结果
     */
    public StoredMedia storeMediaBytes(Long workspaceId, String category, String fileName, byte[] bytes, String contentType) {
        if (bytes == null) {
            return new StoredMedia("", "", "", "", 0L, "");
        }
        StoredObject storedObject = objectStorageService.uploadBytes(
                workspaceId,
                category,
                fileName,
                contentType,
                bytes
        );
        if (storedObject == null) {
            return new StoredMedia("", "", "", "", 0L, "");
        }
        return new StoredMedia(
                storedObject.publicUrl(),
                storedObject.storageKind(),
                storedObject.storageKey(),
                storedObject.checksum(),
                storedObject.sizeBytes(),
                storedObject.contentType()
        );
    }

    /**
     * 媒体存储结果。
     *
     * @param publicUrl   客户端可访问 URL
     * @param storageKind 存储类型
     * @param storageKey  对象存储 Key
     * @param checksum    文件校验和
     * @param sizeBytes   字节大小
     * @param contentType 内容类型
     */
    public record StoredMedia(
            String publicUrl,
            String storageKind,
            String storageKey,
            String checksum,
            Long sizeBytes,
            String contentType
    ) {
    }
}
