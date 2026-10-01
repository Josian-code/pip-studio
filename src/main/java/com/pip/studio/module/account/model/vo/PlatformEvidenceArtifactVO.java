package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.PlatformEvidenceArtifactDTO;
import java.time.LocalDateTime;

/** 联调原件的脱敏索引，ID 以字符串传输。 */
public record PlatformEvidenceArtifactVO(
        String id, String workspaceId, String sha256, long sizeBytes,
        String contentType, String uploaderUserId, LocalDateTime createTime
) {
    public static PlatformEvidenceArtifactVO from(PlatformEvidenceArtifactDTO value) {
        return new PlatformEvidenceArtifactVO(String.valueOf(value.id()),
                String.valueOf(value.workspaceId()), value.sha256(), value.sizeBytes(),
                value.contentType(), String.valueOf(value.uploaderUserId()), value.createTime());
    }
}
