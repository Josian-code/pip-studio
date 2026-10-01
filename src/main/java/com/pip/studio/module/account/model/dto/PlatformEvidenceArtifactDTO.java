package com.pip.studio.module.account.model.dto;

import java.time.LocalDateTime;

/** 有界原件的脱敏元数据，不含私有对象 Key。 */
public record PlatformEvidenceArtifactDTO(
        Long id, Long workspaceId, String sha256, long sizeBytes,
        String contentType, Long uploaderUserId, LocalDateTime createTime
) {}
