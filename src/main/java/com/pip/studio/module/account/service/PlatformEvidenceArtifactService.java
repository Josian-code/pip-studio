package com.pip.studio.module.account.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.config.minio.MinioUtils;
import com.pip.studio.module.account.entity.TbPlatformEvidenceArtifact;
import com.pip.studio.module.account.mapper.TbPlatformEvidenceArtifactMapper;
import com.pip.studio.module.account.model.dto.PlatformEvidenceArtifactDTO;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Objects;
import java.util.regex.Pattern;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_EVIDENCE_EDIT;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_RULE_REVIEW;

/** 独立私有 Bucket 的联调原件读写边界；不生成公共 URL、草稿或规则资格。 */
@Service
@RequiredArgsConstructor
public class PlatformEvidenceArtifactService {
    /** 单份证据原件最大体量，单位字节。 */
    private static final int MAX_BYTES = 5 * 1024 * 1024;
    /** PDF 文件签名。 */
    private static final byte[] PDF = {'%', 'P', 'D', 'F', '-'};
    /** PNG 文件签名。 */
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10};
    /** JPEG 文件签名。 */
    private static final byte[] JPEG = {(byte) 0xff, (byte) 0xd8, (byte) 0xff};
    /** 原请求使用标准小写 UUID。 */
    private static final Pattern REQUEST_ID = Pattern.compile(
            "[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}");
    /** 服务端专属对象前缀；不允许普通素材接口操作此路径。 */
    private static final String OBJECT_PREFIX = "integration-evidence/";
    /** 短数据库事务超时，单位秒。 */
    private static final int TRANSACTION_TIMEOUT_SECONDS = 30;

    private final AdminPermissionService permissions;
    private final WorkspaceService workspaces;
    private final TbPlatformEvidenceArtifactMapper artifacts;
    private final MinioUtils storage;
    private final AuditLogService audit;
    private final PlatformTransactionManager transactionManager;

    /**
     * 有界读取上传文件、计算 SHA-256 后写入专用存储，再用短事务登记索引和审计。
     * 同一上传人原请求键重试只返回相同原件；不调用平台或变更规则。
     *
     * @param actor 实际管理员
     * @param workspaceId 受控测试空间
     * @param requestId 上传原请求键
     * @param file PNG/JPEG/PDF 原件，不允许公开访问
     * @return 不含对象 Key 的原件索引
     */
    public PlatformEvidenceArtifactDTO upload(CurrentUserIdentity actor, Long workspaceId,
            String requestId, MultipartFile file) {
        permissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_EVIDENCE_EDIT);
        requireInput(workspaceId, requestId);
        workspaces.requirePermission(workspaceId, actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        if (file == null || file.isEmpty() || file.getSize() <= 0 || file.getSize() > MAX_BYTES) {
            throw new BusinessException(Code.FILE_UPLOAD_INVALID);
        }
        byte[] bytes;
        try (var input = file.getInputStream()) {
            bytes = input.readNBytes(MAX_BYTES + 1);
        } catch (IOException exception) {
            throw new BusinessException(Code.FILE_UPLOAD_INVALID, exception);
        }
        if (bytes.length == 0 || bytes.length > MAX_BYTES || bytes.length != file.getSize()) {
            throw new BusinessException(Code.FILE_UPLOAD_INVALID);
        }
        String contentType = contentType(bytes);
        String sha256 = DigestUtil.sha256Hex(bytes);
        var previous = find(actor.userId(), requestId);
        if (previous != null) {
            if (!Objects.equals(previous.getWorkspaceId(), workspaceId)
                    || !Objects.equals(previous.getSha256(), sha256)) {
                throw new BusinessException(Code.PLATFORM_VALIDATION_REQUEST_CONFLICT);
            }
            return ref(previous);
        }
        var row = new TbPlatformEvidenceArtifact();
        row.setId(IdWorker.getId());
        row.setWorkspaceId(workspaceId);
        row.setStorageKey(OBJECT_PREFIX + workspaceId + "/" + row.getId());
        row.setSha256(sha256);
        row.setSizeBytes((long) bytes.length);
        row.setContentType(contentType);
        row.setRequestId(requestId);
        row.setCreateUserId(actor.userId());
        try {
            storage.putEvidenceObject(row.getStorageKey(), contentType,
                    new ByteArrayInputStream(bytes), bytes.length);
        } catch (RuntimeException exception) {
            throw new BusinessException(Code.OBJECT_STORAGE_UPLOAD_FAILED, exception);
        }
        try {
            var transaction = new TransactionTemplate(transactionManager);
            transaction.setTimeout(TRANSACTION_TIMEOUT_SECONDS);
            transaction.executeWithoutResult(status -> {
                if (artifacts.insert(row) != 1) {
                    throw new BusinessException(Code.DB_EXCEPTION);
                }
                audit.recordSystemAction(actor.userId(), "platform_evidence_artifact", row.getId(),
                        "socialPlatform.evidence.uploadArtifact", "missing", "stored", "succeeded",
                        String.valueOf(Code.SUCCESS.getCode()), JsonPayloads.objectNode()
                                .put("workspaceId", row.getWorkspaceId()).put("sha256", row.getSha256())
                                .put("sizeBytes", row.getSizeBytes()).put("requestId", requestId));
            });
        } catch (RuntimeException exception) {
            // 事务结果不明时不能删除原件；孤儿对象由后续对账清理。
            var winner = find(actor.userId(), requestId);
            if (winner != null && Objects.equals(winner.getWorkspaceId(), workspaceId)
                    && Objects.equals(winner.getSha256(), sha256)) {
                return ref(winner);
            }
            throw new BusinessException(Code.PLATFORM_VALIDATION_REQUEST_CONFLICT,
                    "证据原件登记未确认，请按原请求键核对后重试");
        }
        return ref(artifacts.selectById(row.getId()));
    }

    /**
     * 原上传人按原请求键恢复索引；不返回或公开文件内容。
     *
     * @param actor 原上传人
     * @param workspaceId 原测试空间
     * @param requestId 原请求 UUID
     * @return 原件索引
     */
    public PlatformEvidenceArtifactDTO byRequest(CurrentUserIdentity actor, Long workspaceId, String requestId) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        requireInput(workspaceId, requestId);
        workspaces.requirePermission(workspaceId, actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        return ref(requireArtifact(find(actor.userId(), requestId), workspaceId));
    }

    /**
     * 只允许上传者或独立规则评审人读回原件并重新计算 SHA-256；不创建公开链接。
     *
     * @param actor 当前管理员
     * @param workspaceId 明确 Workspace
     * @param artifactId 原件 ID
     * @return 完整且已校验摘要的有界字节数组；由 HTTP 层作为附件发送
     */
    public byte[] readVerified(CurrentUserIdentity actor, Long workspaceId, Long artifactId) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        if (workspaceId == null || workspaceId <= 0 || artifactId == null || artifactId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(workspaceId, actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        var row = requireArtifact(artifacts.selectById(artifactId), workspaceId);
        if (Objects.equals(row.getCreateUserId(), actor.userId())) {
            permissions.require(actor, SOCIAL_PLATFORM_EVIDENCE_EDIT);
        } else {
            permissions.require(actor, SOCIAL_PLATFORM_RULE_REVIEW);
        }
        byte[] bytes;
        try (var input = storage.getEvidenceObject(row.getStorageKey())) {
            bytes = input.readNBytes(MAX_BYTES + 1);
        } catch (IOException | RuntimeException exception) {
            throw new BusinessException(Code.OBJECT_STORAGE_READ_FAILED, exception);
        }
        if (bytes.length != row.getSizeBytes() || !DigestUtil.sha256Hex(bytes).equals(row.getSha256())) {
            throw new BusinessException(Code.OBJECT_STORAGE_READ_FAILED);
        }
        audit.recordSystemAction(actor.userId(), "platform_evidence_artifact", row.getId(),
                "socialPlatform.evidence.readArtifact", "stored", "stored", "succeeded",
                String.valueOf(Code.SUCCESS.getCode()), JsonPayloads.objectNode()
                        .put("workspaceId", row.getWorkspaceId()).put("sha256", row.getSha256()));
        return bytes;
    }

    /**
     * 联调提交仅能引用当前提交人已上传且原件摘要匹配的私有对象。
     *
     * @param actor 当前提交人
     * @param workspaceId 明确的测试空间
     * @param reference 十进制原件 ID
     * @param sha256 提交表中声明的摘要
     * @return 已登记的原件元数据，不证明供应商事实
     */
    public PlatformEvidenceArtifactDTO requireUploaded(CurrentUserIdentity actor, Long workspaceId,
            String reference, String sha256) {
        Long id;
        try {
            id = Long.valueOf(reference);
        } catch (NumberFormatException exception) {
            throw new BusinessException(Code.PLATFORM_VALIDATION_RUN_INVALID);
        }
        var row = requireArtifact(artifacts.selectById(id), workspaceId);
        if (!Objects.equals(row.getCreateUserId(), actor.userId())
                || !Objects.equals(row.getSha256(), sha256)) {
            throw new BusinessException(Code.PLATFORM_VALIDATION_RUN_INVALID);
        }
        return ref(row);
    }

    /**
     * 独立评审人核对材料的私有原件归属；历史手工索引不能伪装成受控上传。
     *
     * @param reviewer 有规则评审与目标 Workspace 发布读取权的管理员
     * @param workspaceId 原测试空间
     * @param artifactId 服务端上传的原件 ID
     * @param submitterId 原材料提交者
     * @param sha256 提交记录冻结的摘要
     * @return 不含对象 Key 的受控原件元数据
     */
    public PlatformEvidenceArtifactDTO reviewReference(CurrentUserIdentity reviewer, Long workspaceId,
            Long artifactId, Long submitterId, String sha256) {
        permissions.require(reviewer, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_RULE_REVIEW);
        if (workspaceId == null || workspaceId <= 0 || artifactId == null || artifactId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(workspaceId, reviewer.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        var row = requireArtifact(artifacts.selectById(artifactId), workspaceId);
        if (Objects.equals(row.getCreateUserId(), reviewer.userId())
                || !Objects.equals(row.getCreateUserId(), submitterId)
                || !Objects.equals(row.getSha256(), sha256)) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
        }
        return ref(row);
    }

    private String contentType(byte[] bytes) {
        if (startsWith(bytes, PNG)) {
            return "image/png";
        }
        if (startsWith(bytes, JPEG)) {
            return "image/jpeg";
        }
        if (startsWith(bytes, PDF)) {
            return "application/pdf";
        }
        throw new BusinessException(Code.FILE_UPLOAD_INVALID);
    }

    private boolean startsWith(byte[] bytes, byte[] signature) {
        return bytes.length >= signature.length
                && Arrays.equals(bytes, 0, signature.length, signature, 0, signature.length);
    }

    private void requireInput(Long workspaceId, String requestId) {
        if (workspaceId == null || workspaceId <= 0 || requestId == null || !REQUEST_ID.matcher(requestId).matches()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
    }

    private TbPlatformEvidenceArtifact requireArtifact(TbPlatformEvidenceArtifact row, Long workspaceId) {
        if (row == null || !Objects.equals(row.getWorkspaceId(), workspaceId)
                || !Objects.equals(row.getStorageKey(), OBJECT_PREFIX + workspaceId + "/" + row.getId())
                || row.getSha256() == null
                || row.getSizeBytes() == null || row.getSizeBytes() <= 0 || row.getSizeBytes() > MAX_BYTES) {
            throw new BusinessException(Code.PLATFORM_VALIDATION_RUN_INVALID);
        }
        return row;
    }

    private TbPlatformEvidenceArtifact find(Long userId, String requestId) {
        return artifacts.selectOne(Wrappers.<TbPlatformEvidenceArtifact>lambdaQuery()
                .eq(TbPlatformEvidenceArtifact::getCreateUserId, userId)
                .eq(TbPlatformEvidenceArtifact::getRequestId, requestId));
    }

    private PlatformEvidenceArtifactDTO ref(TbPlatformEvidenceArtifact row) {
        if (row == null || row.getCreateTime() == null) {
            throw new BusinessException(Code.PLATFORM_VALIDATION_RUN_INVALID);
        }
        return new PlatformEvidenceArtifactDTO(row.getId(), row.getWorkspaceId(), row.getSha256(),
                row.getSizeBytes(), row.getContentType(), row.getCreateUserId(), row.getCreateTime());
    }
}
