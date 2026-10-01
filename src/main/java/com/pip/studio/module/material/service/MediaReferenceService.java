package com.pip.studio.module.material.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.TextValues;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 媒体引用解析服务，负责把受控媒体 URL 或对象存储 Key 解析为可读取文件。
 */
@Service
@RequiredArgsConstructor
public class MediaReferenceService {

    private final ObjectStorageService objectStorageService;

    /**
     * 将媒体引用解析为本地可读取文件。
     *
     * @param value 受控媒体 URL 或对象存储引用
     * @return 本地文件路径
     */
    public Path resolveMediaPath(String value) {
        String raw = text(value);
        if (objectStorageService.isObjectStorageReference(raw)) {
            Path objectFile = objectStorageService.downloadToTempFile(raw, suffixFromMediaValue(raw));
            if (objectFile != null && Files.isRegularFile(objectFile)) {
                return objectFile;
            }
            throw new BusinessException(Code.MEDIA_FILE_INVALID);
        }
        throw invalidManagedMediaReference();
    }

    /**
     * 仅解析明确 Workspace 下的媒体引用，用于冻结包的执行，不允许跨空间引用。
     */
    public Path resolveWorkspaceMediaPath(Long workspaceId, String value) {
        String raw = text(value);
        Path objectFile = objectStorageService.downloadWorkspaceToTempFile(
                workspaceId, raw, suffixFromMediaValue(raw));
        if (objectFile != null && Files.isRegularFile(objectFile)) {
            return objectFile;
        }
        throw invalidManagedMediaReference();
    }

    /**
     * 判断是否为平台管理的媒体引用。
     *
     * @param value 媒体引用
     * @return 是对象存储引用时返回 true
     */
    public boolean isManagedMediaReference(String value) {
        return objectStorageService.isObjectStorageReference(text(value));
    }

    /**
     * 判断媒体 Key 是否归属明确空间；不替代资产、MIME 和真实字节证据校验。
     */
    public boolean isWorkspaceManagedMediaReference(Long workspaceId, String value) {
        return objectStorageService.isWorkspaceObjectStorageReference(workspaceId, text(value));
    }

    /**
     * 删除对象存储临时下载文件。
     *
     * @param mediaPath 媒体路径
     */
    public void deleteTemporaryObjectFile(Path mediaPath) {
        if (mediaPath == null) {
            return;
        }
        if (!objectStorageService.isTempObjectFile(mediaPath)) {
            return;
        }
        try {
            Files.deleteIfExists(mediaPath);
        } catch (IOException ignored) {
            // 临时文件清理失败不影响业务主流程。
        }
    }

    /**
     * 从媒体引用推断临时文件后缀。
     *
     * @param value 媒体引用
     * @return 文件后缀
     */
    public String suffixFromMediaValue(String value) {
        String raw = text(value);
        int query = raw.indexOf('?');
        if (query >= 0) {
            raw = raw.substring(0, query);
        }
        int hash = raw.indexOf('#');
        if (hash >= 0) {
            raw = raw.substring(0, hash);
        }
        int slash = raw.lastIndexOf('/');
        String fileName = slash >= 0 ? raw.substring(slash + 1) : raw;
        int dot = fileName.lastIndexOf('.');
        if (dot >= 0 && dot < fileName.length() - 1) {
            return fileName.substring(dot);
        }
        return ".png";
    }

    private BusinessException invalidManagedMediaReference() {
        return new BusinessException(Code.MEDIA_FILE_INVALID);
    }

    private String text(CharSequence value) {
        return TextValues.trimToEmpty(value);
    }
}
