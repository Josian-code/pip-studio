package com.pip.studio.module.material.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.incrementer.IdentifierGenerator;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.ContentJobTypeEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.material.entity.TbMediaAsset;
import com.pip.studio.module.material.mapper.TbMediaAssetMapper;
import com.pip.studio.module.material.model.dto.ImmutableImageRefDTO;
import com.pip.studio.module.material.model.dto.ImmutableImageResourceDTO;
import com.pip.studio.module.material.model.dto.ImmutableImageDeliveryDTO;
import com.pip.studio.module.material.model.dto.MaterialImageInspectionDTO;
import com.pip.studio.module.material.model.dto.LegacyImageSnapshotDTO;
import com.pip.studio.module.material.model.dto.RegisteredImageSnapshotDTO;
import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 复用 tb_media_asset 的不可变创作图片 Owner。字节先写新的随机对象，短事务登记资产与审计。
 * 不调用模型、不建立正文或发布包；没有删除/覆盖入口，不依赖本机缓存或公开 URL。
 */
@Service
@RequiredArgsConstructor
public class ImmutableImageService {
    /** 图片证据及原上传请求的独立版本，不随正文 Schema 递增。 */
    private static final int SCHEMA_VERSION = 1;
    /** 新创作图片的稳定来源值，与旧上传素材区分。 */
    private static final String SOURCE_TYPE = "uploadedCreationImage";
    /** 真实图片生成步骤产物；不能由上传接口自报该来源。 */
    private static final String GENERATED_SOURCE_TYPE = "generatedCreationImage";
    /** 历史对象原样归档，与用户上传、模型生成区分。 */
    private static final String ARCHIVED_SOURCE_TYPE = "archivedLegacyImage";
    /** 内容工作区确定性裁切派生图；原图永远保留。 */
    private static final String CROPPED_SOURCE_TYPE = "croppedCreationImage";
    private static final String CROP_ACTION = "material.image.crop";
    /** 历史图片归档动作；永久键同时绑定旧素材及原记录摘要。 */
    private static final String ARCHIVE_ACTION = "material.image.legacyArchive";
    /** 旧素材存储类型；归档只允许项目对象存储，不开放外部地址。 */
    private static final String LEGACY_STORAGE_KIND = "minio";
    /** 沿用素材库有效状态。 */
    private static final String ACTIVE_STATUS = "active";
    /** 沿用素材类型，不建立第二素材库。 */
    private static final String ASSET_TYPE = "image";
    /** 图片上传审计资源与动作，不记录文件名、字节或对象 Key。 */
    private static final String AUDIT_RESOURCE = "media_asset";
    private static final String UPLOAD_ACTION = "material.image.upload";
    /** 图片生成资产审计，不记录模型输出或提示词。 */
    private static final String GENERATE_ACTION = "material.image.generated";
    /** 接口文件名最大字符数；文件名不是对象路径。 */
    private static final int MAX_FILE_NAME_CHARS = 255;
    /** 单次目录页最多 50 个，页码上限防止无界 offset。 */
    private static final int MAX_PAGE_SIZE = 50;
    private static final int MAX_PAGE_NUMBER = 10_000;
    /** 一次正文准备最多解析 20 个不同图片；不是全量资产扫描。 */
    private static final int MAX_REFERENCES = 20;
    /** 旧编辑器图片引用只用于已登记对象定位，拒绝无界字符串。 */
    private static final int MAX_REGISTERED_REFERENCE_CHARS = 2048;
    /** 首批接受 JPEG/PNG；不开放 SVG、GIF、WebP、音视频或任意二进制。 */
    private static final Set<String> CONTENT_TYPES = Set.of("image/jpeg", "image/png");
    /** 请求键为调用方生成并保留的小写 UUID，不依赖 Redis 过期幂等。 */
    private static final String REQUEST_ID_PATTERN = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";
    /** 步骤键与额度账本一致，一个步骤只对应一张原图。 */
    private static final String STEP_KEY_PATTERN = "[A-Za-z0-9][A-Za-z0-9_.:-]{0,127}";
    /** 持久化图片摘要必须是小写 SHA-256。 */
    private static final String CHECKSUM_PATTERN = "[0-9a-f]{64}";
    /** 平台交付临时文件的独立前缀，不与长期素材或旧下载文件混用。 */
    private static final String DELIVERY_PREFIX = "pip-studio-delivery-image-";

    private final TbMediaAssetMapper assetMapper;
    private final ObjectStorageService storageService;
    private final MaterialImageInspectionService inspectionService;
    private final WorkspaceService workspaceService;
    private final IdentifierGenerator identifierGenerator;
    private final AuditLogService auditService;
    private final PlatformTransactionManager transactionManager;
    private final TbJobMapper jobMapper;

    /**
     * 校验并上传用户明确选择的图片，登记原样字节的不可变证据。
     *
     * @param context 明确空间和操作者，重新检查 material.read/write
     * @param requestId 原上传请求 UUID；相同键必须上传相同文件
     * @param file JPEG/PNG，最多一千万字节、首帧一千六百万像素
     * @return 原或新资产；不裁切、转码、修正方向，不产生正文、Command、Job 或平台副作用
     */
    @Transactional(propagation = Propagation.NEVER)
    public ImmutableImageRefDTO upload(WorkspaceRequestContext context, String requestId, MultipartFile file) {
        requireWrite(context);
        if (requestId == null || !requestId.matches(REQUEST_ID_PATTERN) || file == null || file.isEmpty()
                || file.getSize() > MaterialImageInspectionService.MAX_IMAGE_BYTES) {
            throw new BusinessException(Code.MATERIAL_IMAGE_INVALID);
        }
        String fileName = requireFileName(file.getOriginalFilename());
        byte[] bytes;
        try (var input = file.getInputStream()) {
            bytes = input.readNBytes(MaterialImageInspectionService.MAX_IMAGE_BYTES + 1);
        } catch (IOException exception) {
            throw new BusinessException(Code.MATERIAL_IMAGE_INVALID);
        }
        if (bytes.length == 0 || bytes.length != file.getSize()
                || bytes.length > MaterialImageInspectionService.MAX_IMAGE_BYTES) {
            throw new BusinessException(Code.MATERIAL_IMAGE_INVALID);
        }
        MaterialImageInspectionDTO image;
        try {
            image = inspectionService.inspect(bytes);
        } catch (BusinessException exception) {
            throw new BusinessException(Code.MATERIAL_IMAGE_INVALID);
        }
        String declared = file.getContentType();
        if (!CONTENT_TYPES.contains(image.contentType()) || !matchesSuffix(fileName, image.contentType())
                || declared != null && !declared.isBlank() && !MediaType.APPLICATION_OCTET_STREAM_VALUE.equals(declared)
                    && !image.contentType().equals(mime(declared))) {
            throw new BusinessException(Code.MATERIAL_IMAGE_INVALID);
        }
        String checksum = DigestUtil.sha256Hex(bytes);
        return persistImage(context, requestId, fileName, bytes, image, checksum, SOURCE_TYPE, UPLOAD_ACTION, null);
    }

    /**
     * 定位明确正文中的本空间原图，优先核对同旧作品的唯一素材行，不读取文件。
     * @param context 当前成员，要求素材读取
     * @param contentItemId 原作品 ID
     * @param reference 原正文或图片组中的引用，不接受浏览器自行提供下载地址
     * @return 原记录摘要；未登记素材行时返回对象定位摘要，不能冒充已读取的原图字节证据
     */
    public LegacyImageSnapshotDTO previewLegacyImage(WorkspaceRequestContext context, Long contentItemId, String reference) {
        requireRead(context);
        String key = storageService.storageKey(context.getWorkspaceId(), reference);
        var rows = assetMapper.selectPage(new Page<>(1, 2, false), Wrappers.<TbMediaAsset>lambdaQuery()
                .eq(TbMediaAsset::getWorkspaceId, context.getWorkspaceId())
                .eq(TbMediaAsset::getContentItemId, contentItemId).eq(TbMediaAsset::getStorageKey, key)
                .eq(TbMediaAsset::getAssetType, ASSET_TYPE).eq(TbMediaAsset::getStatus, ACTIVE_STATUS)).getRecords();
        if (rows.isEmpty()) {
            storageService.requireNonImmutableImage(key);
            return new LegacyImageSnapshotDTO(null, legacyObjectHash(context, key),
                    key.substring(key.lastIndexOf('/') + 1));
        }
        if (rows.size() != 1) throw new BusinessException(Code.MATERIAL_IMAGE_DATA_INVALID);
        var row = rows.getFirst();
        return new LegacyImageSnapshotDTO(row.getId(), legacyHash(context, row), row.getFileName());
    }

    /**
     * 核对旧编辑器当前选中的已登记图片，不要求图片已经写入正文。
     * @param context 当前明确空间，要求素材读取
     * @param assetId 可选素材 ID，有值时必须与当前对象引用一致
     * @param reference 当前图片引用，只用于本空间存储 Key 定位，不发起外部 HTTP
     * @return 唯一素材的记录摘要或已登记不可变证据；无登记、歧义及外链全部拒绝
     */
    public RegisteredImageSnapshotDTO previewRegisteredImage(WorkspaceRequestContext context, Long assetId, String reference) {
        requireRead(context);
        if (reference == null || reference.isBlank() || reference.length() > MAX_REGISTERED_REFERENCE_CHARS
                || assetId != null && assetId <= 0) {
            throw new BusinessException(Code.MATERIAL_IMAGE_INVALID);
        }
        String key = storageService.storageKey(context.getWorkspaceId(), reference);
        var rows = assetMapper.selectPage(new Page<>(1, 2, false), Wrappers.<TbMediaAsset>lambdaQuery()
                .eq(TbMediaAsset::getWorkspaceId, context.getWorkspaceId()).eq(TbMediaAsset::getStorageKey, key)
                .eq(TbMediaAsset::getAssetType, ASSET_TYPE).eq(TbMediaAsset::getStatus, ACTIVE_STATUS)).getRecords();
        if (rows.size() != 1 || assetId != null && !assetId.equals(rows.getFirst().getId())) {
            throw new BusinessException(Code.MATERIAL_IMAGE_DATA_INVALID);
        }
        var row = rows.getFirst();
        var image = Boolean.TRUE.equals(row.getImmutable()) ? referenceRow(context, row) : null;
        return new RegisteredImageSnapshotDTO(row.getId(), context.getWorkspaceId(), row.getFileName(),
                image == null ? legacyHash(context, row) : null, image);
    }

    /**
     * 受控复制旧素材字节到新的不可变对象，不修改原素材、不访问外链或调用模型。
     * @param context 当前空间及操作者，要求素材读写
     * @param assetId 用户已查看的旧素材 ID
     * @param expectedSourceHash 原记录摘要，变化则拒绝，不猜最新素材
     * @param requestId 永久归档 UUID；同键必须指向同一原件
     * @return 原或新不可变图片；超时可按原 UUID 只读恢复
     */
    @Transactional(propagation = Propagation.NEVER)
    public ImmutableImageRefDTO archiveLegacyImage(WorkspaceRequestContext context, Long assetId,
                                                   String expectedSourceHash, String requestId) {
        requireWrite(context);
        if (assetId == null || assetId <= 0 || expectedSourceHash == null
                || !expectedSourceHash.matches(CHECKSUM_PATTERN)
                || requestId == null || !requestId.matches(REQUEST_ID_PATTERN)) {
            throw new BusinessException(Code.MATERIAL_IMAGE_INVALID);
        }
        var previous = assetMapper.findImageIngest(context.getWorkspaceId(), context.getOperatorUserId(), requestId);
        if (previous != null) {
            if (!ARCHIVED_SOURCE_TYPE.equals(previous.getSourceType())) {
                throw new BusinessException(Code.MATERIAL_IMAGE_REQUEST_CONFLICT);
            }
            var provenance = archiveProvenance(previous);
            if (!assetId.toString().equals(provenance.path("assetId").asText())
                    || !expectedSourceHash.equals(provenance.path("sourceHash").asText())) {
                throw new BusinessException(Code.MATERIAL_IMAGE_REQUEST_CONFLICT);
            }
            return referenceRow(context, previous);
        }
        var row = assetMapper.selectOne(Wrappers.<TbMediaAsset>lambdaQuery()
                .eq(TbMediaAsset::getWorkspaceId, context.getWorkspaceId()).eq(TbMediaAsset::getId, assetId));
        if (!expectedSourceHash.equals(legacyHash(context, row))) {
            throw new BusinessException(Code.MATERIAL_IMAGE_DATA_INVALID);
        }
        var resource = storageService.openObject(context.getWorkspaceId(), row.getStorageKey());
        byte[] bytes;
        try (var input = resource.inputStream()) {
            if (resource.sizeBytes() <= 0 || resource.sizeBytes() > MaterialImageInspectionService.MAX_IMAGE_BYTES) {
                throw new BusinessException(Code.MATERIAL_IMAGE_INVALID);
            }
            bytes = input.readNBytes(MaterialImageInspectionService.MAX_IMAGE_BYTES + 1);
            if (bytes.length != resource.sizeBytes()) throw new BusinessException(Code.MATERIAL_IMAGE_DATA_INVALID);
        } catch (IOException exception) {
            throw new BusinessException(Code.OBJECT_STORAGE_READ_FAILED);
        }
        var image = inspectionService.inspect(bytes);
        String checksum = DigestUtil.sha256Hex(bytes);
        if (!CONTENT_TYPES.contains(image.contentType())
                || row.getChecksum() != null && !row.getChecksum().isBlank() && !checksum.equals(row.getChecksum())
                || row.getSizeBytes() != null && row.getSizeBytes() > 0 && row.getSizeBytes() != bytes.length
                || row.getWidth() != null && row.getWidth() > 0 && row.getWidth() != image.width()
                || row.getHeight() != null && row.getHeight() > 0 && row.getHeight() != image.height()) {
            throw new BusinessException(Code.MATERIAL_IMAGE_DATA_INVALID);
        }
        var provenance = JsonPayloads.objectNode().put("assetId", assetId.toString()).put("sourceHash", expectedSourceHash);
        return persistImage(context, requestId, "legacy-" + assetId + "." + image.suffix(), bytes,
                image, checksum, ARCHIVED_SOURCE_TYPE, ARCHIVE_ACTION, provenance);
    }

    /**
     * 只读恢复精确历史图片的原归档结果，不重新复制或创建对象。
     * @param context 原空间及当前原操作者，要求素材读取
     * @param requestId 原永久 UUID
     * @param assetId 已查看的原素材 ID
     * @param expectedSourceHash 已查看的旧图片记录摘要
     * @return 已登记原件；未找到不代表原请求失败
     */
    public ImmutableImageRefDTO recoverLegacyImage(WorkspaceRequestContext context, String requestId,
                                                   Long assetId, String expectedSourceHash) {
        requireRead(context);
        if (requestId == null || !requestId.matches(REQUEST_ID_PATTERN) || assetId == null || assetId <= 0
                || expectedSourceHash == null || !expectedSourceHash.matches(CHECKSUM_PATTERN)) {
            throw new BusinessException(Code.MATERIAL_IMAGE_INVALID);
        }
        var row = assetMapper.findImageIngest(context.getWorkspaceId(), context.getOperatorUserId(), requestId);
        if (row == null) throw new BusinessException(Code.RESOURCE_NOT_FOUND);
        if (!ARCHIVED_SOURCE_TYPE.equals(row.getSourceType())) throw new BusinessException(Code.MATERIAL_IMAGE_REQUEST_CONFLICT);
        var provenance = archiveProvenance(row);
        if (!assetId.toString().equals(provenance.path("assetId").asText())
                || !expectedSourceHash.equals(provenance.path("sourceHash").asText())) {
            throw new BusinessException(Code.MATERIAL_IMAGE_REQUEST_CONFLICT);
        }
        return referenceRow(context, row);
    }

    /**
     * 归档旧正文明确引用但没有素材行的历史对象，不补写或伪造旧素材记录。
     * @param context 当前空间与操作者，要求素材读写
     * @param reference 内容 Owner 从已核对正文取出的对象引用，不能来自任意前端地址
     * @param expectedSourceHash 已查看的原对象定位摘要，不是未读取字节的预声明摘要
     * @param requestId 原永久 UUID
     * @return 新或原不可变图片；归档所得真实字节须继续由用户审阅
     */
    @Transactional(propagation = Propagation.NEVER)
    public ImmutableImageRefDTO archiveLegacyObject(WorkspaceRequestContext context, String reference,
                                                    String expectedSourceHash, String requestId) {
        requireWrite(context);
        String key = requireLegacyObjectRequest(context, reference, expectedSourceHash, requestId);
        var previous = assetMapper.findImageIngest(context.getWorkspaceId(), context.getOperatorUserId(), requestId);
        if (previous != null) return recoverLegacyObject(context, reference, expectedSourceHash, requestId);
        var resource = storageService.openObject(context.getWorkspaceId(), key);
        byte[] bytes;
        try (var input = resource.inputStream()) {
            if (resource.sizeBytes() <= 0 || resource.sizeBytes() > MaterialImageInspectionService.MAX_IMAGE_BYTES) {
                throw new BusinessException(Code.MATERIAL_IMAGE_INVALID);
            }
            bytes = input.readNBytes(MaterialImageInspectionService.MAX_IMAGE_BYTES + 1);
            if (bytes.length != resource.sizeBytes()) throw new BusinessException(Code.MATERIAL_IMAGE_DATA_INVALID);
        } catch (IOException exception) {
            throw new BusinessException(Code.OBJECT_STORAGE_READ_FAILED);
        }
        var image = inspectionService.inspect(bytes);
        if (!CONTENT_TYPES.contains(image.contentType())) throw new BusinessException(Code.MATERIAL_IMAGE_INVALID);
        var provenance = JsonPayloads.objectNode().put("assetId", "").put("sourceHash", expectedSourceHash).put("storageKey", key);
        return persistImage(context, requestId, "legacy-" + expectedSourceHash + "." + image.suffix(), bytes,
                image, DigestUtil.sha256Hex(bytes), ARCHIVED_SOURCE_TYPE, ARCHIVE_ACTION, provenance);
    }

    /**
     * 只读恢复没有旧素材行的原对象归档，精确核对原定位与永久请求键。
     * @param context 当前原操作者和空间，要求素材读取
     * @param reference 原正文对象引用
     * @param expectedSourceHash 原对象定位摘要
     * @param requestId 原永久 UUID
     * @return 已提交不可变原件，不读取或重写旧对象
     */
    public ImmutableImageRefDTO recoverLegacyObject(WorkspaceRequestContext context, String reference,
                                                    String expectedSourceHash, String requestId) {
        requireRead(context);
        String key = requireLegacyObjectRequest(context, reference, expectedSourceHash, requestId);
        var row = assetMapper.findImageIngest(context.getWorkspaceId(), context.getOperatorUserId(), requestId);
        if (row == null) throw new BusinessException(Code.RESOURCE_NOT_FOUND);
        if (!ARCHIVED_SOURCE_TYPE.equals(row.getSourceType())) throw new BusinessException(Code.MATERIAL_IMAGE_REQUEST_CONFLICT);
        var provenance = archiveProvenance(row);
        if (!key.equals(provenance.path("storageKey").asText())
                || !expectedSourceHash.equals(provenance.path("sourceHash").asText())
                || !provenance.path("assetId").asText().isEmpty()) {
            throw new BusinessException(Code.MATERIAL_IMAGE_REQUEST_CONFLICT);
        }
        return referenceRow(context, row);
    }

    private String requireLegacyObjectRequest(WorkspaceRequestContext context, String reference, String hash, String requestId) {
        if (requestId == null || !requestId.matches(REQUEST_ID_PATTERN) || hash == null || !hash.matches(CHECKSUM_PATTERN)) {
            throw new BusinessException(Code.MATERIAL_IMAGE_INVALID);
        }
        String key = storageService.storageKey(context.getWorkspaceId(), reference);
        if (!hash.equals(legacyObjectHash(context, key))) throw new BusinessException(Code.MATERIAL_IMAGE_DATA_INVALID);
        return key;
    }

    /** 只声明对象定位身份；首次真实字节证据在归档后产生，不能冒充旧文件不可变证明。 */
    private String legacyObjectHash(WorkspaceRequestContext context, String key) {
        storageService.requireNonImmutableImage(key);
        return DigestUtil.sha256Hex(JsonPayloads.toJsonString(JsonPayloads.objectNode()
                .put("workspaceId", context.getWorkspaceId().toString()).put("storageKey", key)));
    }

    /** 共用上传与历史归档的对象写入、永久幂等与短事务登记，不创建 MultipartFile 兼容层。 */
    private ImmutableImageRefDTO persistImage(WorkspaceRequestContext context, String requestId, String fileName,
                                               byte[] bytes, MaterialImageInspectionDTO image, String checksum,
                                               String sourceType, String action, JsonNode provenance) {
        String baseHash = requestHash(action, fileName, image.contentType(), bytes.length, checksum, image.width(), image.height());
        String requestHash = provenance == null ? baseHash : archiveRequestHash(baseHash, provenance);
        var previous = assetMapper.findImageIngest(context.getWorkspaceId(), context.getOperatorUserId(), requestId);
        if (previous != null) {
            requireWrite(context);
            return replay(context, previous, requestHash, sourceType);
        }
        var stored = storageService.uploadBytes(context.getWorkspaceId(), ObjectStorageService.IMMUTABLE_IMAGE_SCENE,
                "image." + image.suffix(), image.contentType(), bytes);
        if (stored == null || !checksum.equals(stored.checksum()) || stored.sizeBytes() != bytes.length) {
            throw new BusinessException(Code.OBJECT_STORAGE_UPLOAD_FAILED);
        }
        var row = new TbMediaAsset();
        row.setId(identifierGenerator.nextId(row).longValue());
        row.setWorkspaceId(context.getWorkspaceId());
        row.setAssetType(ASSET_TYPE);
        row.setSourceType(sourceType);
        if (provenance != null) row.setMetaJson(JsonPayloads.toJsonString(
                JsonPayloads.objectNode().set("legacyArchive", provenance)));
        row.setStorageKind(ObjectStorageService.STORAGE_KIND);
        row.setStorageKey(stored.storageKey());
        row.setFileName(fileName);
        row.setContentType(image.contentType());
        row.setSizeBytes((long) bytes.length);
        row.setChecksum(checksum);
        row.setWidth(image.width());
        row.setHeight(image.height());
        row.setImmutable(true);
        row.setIngestRequestId(requestId);
        row.setIngestRequestHash(requestHash);
        row.setStatus(ACTIVE_STATUS);
        row.setVersion(0L);
        row.setDeleted(0);
        row.setCreateUserId(context.getOperatorUserId());
        row.setUpdateUserId(context.getOperatorUserId());
        var transaction = new TransactionTemplate(transactionManager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        // 不在异常/并发冲突后自动删对象：数据库提交结果可能未知，清理必须另有引用核验与保留策略。
        return Objects.requireNonNull(transaction.execute(status -> {
            requireWrite(context);
            if (provenance != null && !provenance.path("assetId").asText().isEmpty()
                    && !provenance.path("sourceHash").asText().equals(legacyHash(context,
                    assetMapper.lockLegacyImage(context.getWorkspaceId(), Long.valueOf(provenance.path("assetId").asText()))))) {
                throw new BusinessException(Code.MATERIAL_IMAGE_DATA_INVALID);
            }
            if (assetMapper.insertImmutableImageIfAbsent(row) == 0) {
                return replay(context, assetMapper.findImageIngest(context.getWorkspaceId(),
                        context.getOperatorUserId(), requestId), requestHash, sourceType);
            }
            auditService.recordWorkspaceAction(context, AUDIT_RESOURCE, row.getId(), action, "", ACTIVE_STATUS,
                    JsonPayloads.objectNode().put("checksum", checksum).put("sizeBytes", bytes.length)
                            .put("width", image.width()).put("height", image.height()));
            return referenceRow(context, row);
        }));
    }

    /**
     * 将图片生成步骤的真实字节登记为不可变资产；只有持有有效图片 Job 租约的 Worker 可调用。
     * 一步一图，调用方必须先完成该步的预算许可；本方法不调用模型、不结算费用或生成正文。
     *
     * @param lease 原图片生成 Job 的当前领取身份
     * @param stepKey 与原生成步骤及预算账本相同的稳定键
     * @param bytes 模型返回的完整 JPEG/PNG 原始字节，不接受 URL 或预声明尺寸
     * @return 原或新资产证据；同一步不同图片拒绝覆盖
     */
    @Transactional(propagation = Propagation.NEVER)
    public ImmutableImageRefDTO ingestGenerated(JobExecutionLeaseDTO lease, String stepKey, byte[] bytes) {
        if (lease == null || !ContentJobTypeEnum.supportsImageStep(lease.jobType(), stepKey)
                || lease.workspaceId() == null || lease.operatorUserId() == null
                || lease.jobId() == null || lease.jobId() <= 0
                || stepKey == null || !stepKey.matches(STEP_KEY_PATTERN)
                || bytes == null || bytes.length == 0 || bytes.length > MaterialImageInspectionService.MAX_IMAGE_BYTES) {
            throw new BusinessException(Code.MATERIAL_IMAGE_INVALID);
        }
        var context = WorkspaceRequestContext.builder().workspaceId(lease.workspaceId())
                .operatorUserId(lease.operatorUserId()).traceId(lease.traceId()).requestSource(GENERATE_ACTION).build();
        requireWrite(context);
        requireActiveImageLease(lease);
        MaterialImageInspectionDTO image;
        try {
            image = inspectionService.inspect(bytes);
        } catch (BusinessException exception) {
            throw new BusinessException(Code.MATERIAL_IMAGE_INVALID);
        }
        if (!CONTENT_TYPES.contains(image.contentType())) {
            throw new BusinessException(Code.MATERIAL_IMAGE_INVALID);
        }
        String checksum = DigestUtil.sha256Hex(bytes);
        String fileName = requireFileName("generated-" + lease.jobId() + "-" + stepKey + "." + image.suffix());
        String requestId = UUID.nameUUIDFromBytes((GENERATE_ACTION + ":" + lease.workspaceId() + ":"
                + lease.jobId() + ":" + stepKey).getBytes(StandardCharsets.UTF_8)).toString();
        String hash = requestHash(GENERATE_ACTION, fileName, image.contentType(), bytes.length,
                checksum, image.width(), image.height());
        var previous = assetMapper.findImageIngest(lease.workspaceId(), lease.operatorUserId(), requestId);
        if (previous != null) {
            return replay(context, previous, hash, GENERATED_SOURCE_TYPE);
        }
        var stored = storageService.uploadBytes(lease.workspaceId(), ObjectStorageService.IMMUTABLE_IMAGE_SCENE,
                "image." + image.suffix(), image.contentType(), bytes);
        if (stored == null || !checksum.equals(stored.checksum()) || stored.sizeBytes() != bytes.length) {
            throw new BusinessException(Code.OBJECT_STORAGE_UPLOAD_FAILED);
        }
        var row = new TbMediaAsset();
        row.setId(identifierGenerator.nextId(row).longValue());
        row.setWorkspaceId(lease.workspaceId());
        row.setAssetType(ASSET_TYPE);
        row.setSourceType(GENERATED_SOURCE_TYPE);
        row.setStorageKind(ObjectStorageService.STORAGE_KIND);
        row.setStorageKey(stored.storageKey());
        row.setFileName(fileName);
        row.setContentType(image.contentType());
        row.setSizeBytes((long) bytes.length);
        row.setChecksum(checksum);
        row.setWidth(image.width());
        row.setHeight(image.height());
        row.setImmutable(true);
        row.setIngestRequestId(requestId);
        row.setIngestRequestHash(hash);
        row.setStatus(ACTIVE_STATUS);
        row.setVersion(0L);
        row.setDeleted(0);
        row.setCreateUserId(lease.operatorUserId());
        row.setUpdateUserId(lease.operatorUserId());
        var transaction = new TransactionTemplate(transactionManager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        // 数据库结果未知时保留对象；不得删除可能已被并发事务引用的不可变原件。
        return Objects.requireNonNull(transaction.execute(status -> {
            requireWrite(context);
            requireExecutionLease(lease);
            if (assetMapper.insertImmutableImageIfAbsent(row) == 0) {
                return replay(context, assetMapper.findImageIngest(lease.workspaceId(),
                        lease.operatorUserId(), requestId), hash, GENERATED_SOURCE_TYPE);
            }
            auditService.recordWorkspaceAction(context, AUDIT_RESOURCE, row.getId(), GENERATE_ACTION, "", ACTIVE_STATUS,
                    JsonPayloads.objectNode().put("jobId", lease.jobId().toString()).put("stepKey", stepKey)
                            .put("checksum", checksum).put("sizeBytes", bytes.length)
                            .put("width", image.width()).put("height", image.height()));
            return referenceRow(context, row);
        }));
    }

    private void requireActiveImageLease(JobExecutionLeaseDTO lease) {
        var transaction = new TransactionTemplate(transactionManager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        transaction.executeWithoutResult(status -> requireExecutionLease(lease));
    }

    private void requireExecutionLease(JobExecutionLeaseDTO lease) {
        if (lease == null || lease.workspaceId() == null || lease.jobId() == null
                || lease.executionToken() == null || lease.executionToken().isBlank()) {
            throw new BusinessException(Code.JOB_LEASE_LOST);
        }
        var job = jobMapper.selectById(lease.jobId());
        if (job == null || !Objects.equals(job.getWorkspaceId(), lease.workspaceId())
                || !"running".equals(job.getStatus())
                || !Objects.equals(job.getExecutionToken(), lease.executionToken())) {
            throw new BusinessException(Code.JOB_LEASE_LOST);
        }
    }

    /**
     * 读取当前空间不可变图片证据，不访问对象存储，不把旧可变素材冒充不可变资产。
     *
     * @param context 当前有效成员，要求 material.read
     * @param assetId 素材 ID
     * @return 原文件证据，无对象 Key 或公开地址
     */
    public ImmutableImageRefDTO reference(WorkspaceRequestContext context, Long assetId) {
        requireRead(context);
        return referenceRow(context, requireRow(context, assetId));
    }

    /**
     * 只读恢复当前操作者的原上传或历史归档结果，不重新写入或复活已删除记录。
     *
     * @param context 当前有效空间成员，要求 material.read
     * @param requestId 原图片上传/归档 UUID；不能查询其他操作者的请求
     * @return 原成功资产；未找到只表示本次读取没有已提交结果，不证明旧请求失败
     */
    public ImmutableImageRefDTO recover(WorkspaceRequestContext context, String requestId) {
        requireRead(context);
        if (requestId == null || !requestId.matches(REQUEST_ID_PATTERN)) {
            throw new BusinessException(Code.MATERIAL_IMAGE_INVALID);
        }
        var row = assetMapper.findImageIngest(context.getWorkspaceId(), context.getOperatorUserId(), requestId);
        if (row == null || !Set.of(SOURCE_TYPE, ARCHIVED_SOURCE_TYPE).contains(row.getSourceType())) {
            throw new BusinessException(Code.RESOURCE_NOT_FOUND);
        }
        return referenceRow(context, row);
    }

    /** 只读恢复同操作者原图片任务已归档的字节事实；没有结果返回null，不代表可以重新调用模型。 */
    public ImmutableImageRefDTO recoverGenerated(WorkspaceRequestContext context, Long jobId, String stepKey) {
        requireRead(context);
        if (jobId == null || jobId <= 0 || stepKey == null || !stepKey.matches(STEP_KEY_PATTERN))
            throw new BusinessException(Code.MATERIAL_IMAGE_INVALID);
        String requestId = UUID.nameUUIDFromBytes((GENERATE_ACTION + ":" + context.getWorkspaceId() + ":"
                + jobId + ":" + stepKey).getBytes(StandardCharsets.UTF_8)).toString();
        var row = assetMapper.findImageIngest(context.getWorkspaceId(), context.getOperatorUserId(), requestId);
        if (row == null) return null;
        if (!GENERATED_SOURCE_TYPE.equals(row.getSourceType())) throw new BusinessException(Code.MATERIAL_IMAGE_DATA_INVALID);
        return referenceRow(context, row);
    }

    /**
     * 只读恢复内容工作区裁切产生的不可变图片，不重新读取原图或创建新资产。
     *
     * @param context 当前有效空间成员
     * @param requestId 原裁切请求键
     * @return 已登记裁切资产；未找到返回 null
     */
    public ImmutableImageRefDTO recoverCrop(WorkspaceRequestContext context, String requestId, String expectedRequestHash) {
        requireRead(context);
        if (requestId == null || !requestId.matches(REQUEST_ID_PATTERN)) {
            throw new BusinessException(Code.MATERIAL_IMAGE_INVALID);
        }
        if (expectedRequestHash == null || !expectedRequestHash.matches(CHECKSUM_PATTERN)) {
            throw new BusinessException(Code.MATERIAL_IMAGE_INVALID);
        }
        var row = assetMapper.findImageIngestByRequest(context.getWorkspaceId(),
                context.getOperatorUserId(), requestId);
        if (row == null) return null;
        if (!CROPPED_SOURCE_TYPE.equals(row.getSourceType())) {
            throw new BusinessException(Code.MATERIAL_IMAGE_REQUEST_CONFLICT);
        }
        if (!Objects.equals(row.getIngestRequestHash(), expectedRequestHash)) {
            throw new BusinessException(Code.MATERIAL_IMAGE_REQUEST_CONFLICT);
        }
        return referenceRow(context, row);
    }

    /**
     * 有界解析正文将引用的不可变图片，保持调用方顺序，不进行全库扫描或外部访问。
     *
     * @param context 当前有效空间成员，要求 material.read
     * @param assetIds 最多 20 个不同正 ID；角色和正文位置仍归 content 管理
     * @return 与输入同序的服务端图片证据，任何缺失或不一致均拒绝
     */
    public List<ImmutableImageRefDTO> references(WorkspaceRequestContext context, List<Long> assetIds) {
        requireRead(context);
        if (assetIds == null || assetIds.size() > MAX_REFERENCES
                || assetIds.stream().anyMatch(id -> id == null || id <= 0)
                || assetIds.stream().distinct().count() != assetIds.size()) {
            throw new BusinessException(Code.MATERIAL_IMAGE_INVALID);
        }
        if (assetIds.isEmpty()) return List.of();
        var rows = assetMapper.selectList(imageRows(context).in(TbMediaAsset::getId, assetIds));
        var refs = rows.stream().map(row -> referenceRow(context, row))
                .collect(Collectors.toMap(ImmutableImageRefDTO::assetId, Function.identity()));
        if (refs.size() != assetIds.size()) throw new BusinessException(Code.RESOURCE_NOT_FOUND);
        return assetIds.stream().map(refs::get).toList();
    }

    /**
     * 物理分页读取当前空间的不可变图片，旧可变素材不混入此目录。
     *
     * @param context 当前成员，要求 material.read
     * @param page 页码，从 1 开始，最多一万页
     * @param size 每页 1 至 50 条
     * @return 图片证据目录，不生成临时 URL、不读取图片字节
     */
    public PageResponseVO<ImmutableImageRefDTO> list(WorkspaceRequestContext context, int page, int size) {
        requireRead(context);
        if (page < 1 || page > MAX_PAGE_NUMBER || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var result = assetMapper.selectPage(new Page<>(page, size), imageRows(context).orderByDesc(TbMediaAsset::getId));
        return new PageResponseVO<>(result.getRecords().stream().map(row -> referenceRow(context, row)).toList(), result.getTotal());
    }

    /**
     * 重新鉴权并有界读取原始字节，在返回任何图片前核对真实 SHA-256 和 MIME。
     *
     * @param context 当前有效成员，要求 material.read
     * @param assetId 不可变资产 ID
     * @param expectedChecksum 调用方已查看的原图片摘要，不能用新对象静默替换旧图
     * @return 已核对字节，不创建公开/签名 URL，不重写资产或缓存至本地文件
     */
    @Transactional(propagation = Propagation.NEVER)
    public ImmutableImageResourceDTO read(WorkspaceRequestContext context, Long assetId, String expectedChecksum) {
        requireRead(context);
        var row = requireRow(context, assetId);
        var ref = referenceRow(context, row);
        if (!Objects.equals(ref.checksum(), expectedChecksum)) {
            throw new BusinessException(Code.MATERIAL_IMAGE_DATA_INVALID);
        }
        var resource = storageService.openObject(context.getWorkspaceId(), row.getStorageKey());
        byte[] bytes;
        try (var input = resource.inputStream()) {
            if (resource.sizeBytes() != ref.sizeBytes() || !ref.contentType().equals(mime(resource.contentType()))) {
                throw new BusinessException(Code.MATERIAL_IMAGE_DATA_INVALID);
            }
            bytes = input.readNBytes(Math.toIntExact(ref.sizeBytes() + 1));
        } catch (IOException exception) {
            throw new BusinessException(Code.OBJECT_STORAGE_READ_FAILED);
        }
        if (bytes.length != ref.sizeBytes() || !ref.checksum().equals(DigestUtil.sha256Hex(bytes))) {
            throw new BusinessException(Code.MATERIAL_IMAGE_DATA_INVALID);
        }
        requireRead(context);
        if (!ref.equals(referenceRow(context, requireRow(context, assetId)))) {
            throw new BusinessException(Code.MATERIAL_IMAGE_DATA_INVALID);
        }
        return new ImmutableImageResourceDTO(ref, bytes);
    }

    /**
     * 重新核对冻结图片并创建短期本地交付文件；必须在发布数据库事务之外调用。
     *
     * @param context 当前执行操作者及 Workspace，需 material.read
     * @param assetId 冻结清单内的图片资产 ID
     * @param expectedChecksum 冻结 SHA-256；变化时拒绝而非替换
     * @return 已核对的原图片及临时路径，调用者须在 finally 释放
     */
    @Transactional(propagation = Propagation.NEVER)
    public ImmutableImageDeliveryDTO materializeForDelivery(
            WorkspaceRequestContext context, Long assetId, String expectedChecksum) {
        var resource = read(context, assetId, expectedChecksum);
        Path path = null;
        try {
            path = Files.createTempFile(DELIVERY_PREFIX,
                    "image/png".equals(resource.image().contentType()) ? ".png" : ".jpg");
            Files.write(path, resource.bytes());
            return new ImmutableImageDeliveryDTO(resource.image(), path);
        } catch (IOException exception) {
            releaseDeliveryFile(path);
            throw new BusinessException(Code.OBJECT_STORAGE_READ_FAILED);
        }
    }

    /**
     * 只释放本服务创建的短期交付文件；不操作图片资产和对象存储。
     *
     * @param path 本次执行得到的临时路径，空值安全
     */
    public void releaseDeliveryFile(Path path) {
        if (path == null || path.getFileName() == null
                || !path.getFileName().toString().startsWith(DELIVERY_PREFIX)
                || !path.toAbsolutePath().normalize().getParent()
                    .equals(Path.of(System.getProperty("java.io.tmpdir")).toAbsolutePath().normalize())) {
            return;
        }
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // 执行结果不能由临时文件清理异常覆盖；后续由临时目录保留策略处理。
        }
    }

    private TbMediaAsset requireRow(WorkspaceRequestContext context, Long id) {
        if (id == null || id <= 0) throw new BusinessException(Code.MATERIAL_IMAGE_INVALID);
        var row = assetMapper.selectOne(imageRows(context).eq(TbMediaAsset::getId, id));
        if (row == null) throw new BusinessException(Code.RESOURCE_NOT_FOUND);
        return row;
    }

    /** 目录与引用只选图片证据，不批量读取 Prompt、平台元数据等大字段。 */
    private LambdaQueryWrapper<TbMediaAsset> imageRows(WorkspaceRequestContext context) {
        return Wrappers.<TbMediaAsset>lambdaQuery().select(TbMediaAsset::getId, TbMediaAsset::getWorkspaceId,
                TbMediaAsset::getAssetType, TbMediaAsset::getSourceType, TbMediaAsset::getStorageKind,
                TbMediaAsset::getStorageKey, TbMediaAsset::getFileName, TbMediaAsset::getContentType,
                TbMediaAsset::getSizeBytes, TbMediaAsset::getChecksum, TbMediaAsset::getWidth, TbMediaAsset::getHeight,
                TbMediaAsset::getImmutable, TbMediaAsset::getIngestRequestId, TbMediaAsset::getIngestRequestHash,
                TbMediaAsset::getStatus, TbMediaAsset::getVersion, TbMediaAsset::getDeleted, TbMediaAsset::getMetaJson)
                .eq(TbMediaAsset::getWorkspaceId, context.getWorkspaceId()).eq(TbMediaAsset::getImmutable, true)
                .eq(TbMediaAsset::getStatus, ACTIVE_STATUS);
    }

    private ImmutableImageRefDTO replay(WorkspaceRequestContext context, TbMediaAsset row, String requestHash, String sourceType) {
        if (row == null || !Objects.equals(row.getSourceType(), sourceType)
                || !Objects.equals(row.getIngestRequestHash(), requestHash)) {
            throw new BusinessException(Code.MATERIAL_IMAGE_REQUEST_CONFLICT);
        }
        return referenceRow(context, row);
    }

    /** 对象只能出自本 Owner 的随机目录，历史/被篡改/被逻辑删除的记录不能复活。 */
    private ImmutableImageRefDTO referenceRow(WorkspaceRequestContext context, TbMediaAsset row) {
        String prefix = "pipfile/" + context.getWorkspaceId() + "/" + ObjectStorageService.IMMUTABLE_IMAGE_SCENE + "/";
        if (row == null || !Objects.equals(row.getWorkspaceId(), context.getWorkspaceId()) || row.getId() == null
                || row.getId() <= 0 || !Boolean.TRUE.equals(row.getImmutable()) || !Objects.equals(row.getDeleted(), 0)
                || !Objects.equals(row.getVersion(), 0L) || !ACTIVE_STATUS.equals(row.getStatus())
                || !ASSET_TYPE.equals(row.getAssetType())
                || !Set.of(SOURCE_TYPE, GENERATED_SOURCE_TYPE, ARCHIVED_SOURCE_TYPE, CROPPED_SOURCE_TYPE)
                    .contains(row.getSourceType())
                || !ObjectStorageService.STORAGE_KIND.equals(row.getStorageKind())
                || row.getStorageKey() == null || !row.getStorageKey().startsWith(prefix)
                || !row.getStorageKey().substring(prefix.length()).matches("[0-9]{4}/[0-9]{2}/[0-9]{2}/"
                    + REQUEST_ID_PATTERN + "-image\\.(jpg|png)")
                || row.getChecksum() == null || !row.getChecksum().matches(CHECKSUM_PATTERN)
                || row.getContentType() == null || !CONTENT_TYPES.contains(row.getContentType())
                || row.getSizeBytes() == null || row.getSizeBytes() <= 0
                || row.getSizeBytes() > MaterialImageInspectionService.MAX_IMAGE_BYTES
                || row.getWidth() == null || row.getHeight() == null || row.getWidth() <= 0 || row.getHeight() <= 0
                || (long) row.getWidth() * row.getHeight() > MaterialImageInspectionService.MAX_IMAGE_PIXELS
                || row.getIngestRequestId() == null || !row.getIngestRequestId().matches(REQUEST_ID_PATTERN)
                || !Objects.equals(row.getIngestRequestHash(), evidenceRequestHash(row))) {
            throw new BusinessException(Code.MATERIAL_IMAGE_DATA_INVALID);
        }
        requireFileName(row.getFileName());
        if (!matchesSuffix(row.getFileName(), row.getContentType())) throw new BusinessException(Code.MATERIAL_IMAGE_DATA_INVALID);
        return new ImmutableImageRefDTO(SCHEMA_VERSION, row.getId(), row.getWorkspaceId(), row.getFileName(),
                row.getContentType(), row.getSizeBytes(), row.getWidth(), row.getHeight(), row.getChecksum());
    }

    /**
     * 从不可变原图派生裁切图片，使用永久请求键幂等登记，不修改原资产。
     *
     * @param context 当前空间及操作者
     * @param sourceAssetId 原图片资产
     * @param expectedChecksum 原图片证据摘要
     * @param x 裁切左上角 X
     * @param y 裁切左上角 Y
     * @param width 裁切宽度
     * @param height 裁切高度
     * @param requestId 永久裁切请求键
     * @return 裁切后的不可变图片证据
     */
    @Transactional(propagation = Propagation.NEVER)
    public ImmutableImageRefDTO crop(WorkspaceRequestContext context, Long sourceAssetId, String expectedChecksum,
            int x, int y, int width, int height, String requestId, String requestHash) {
        requireWrite(context);
        if (requestId == null || !requestId.matches(REQUEST_ID_PATTERN)
                || sourceAssetId == null || sourceAssetId <= 0 || expectedChecksum == null
                || !expectedChecksum.matches(CHECKSUM_PATTERN) || requestHash == null
                || !requestHash.matches(CHECKSUM_PATTERN) || x < 0 || y < 0 || width <= 0 || height <= 0) {
            throw new BusinessException(Code.MATERIAL_IMAGE_INVALID);
        }
        var source = read(context, sourceAssetId, expectedChecksum);
        if ((long) x + width > source.image().width() || (long) y + height > source.image().height()) {
            throw new BusinessException(Code.MATERIAL_IMAGE_INVALID);
        }
        var previous = assetMapper.findImageIngestByRequest(context.getWorkspaceId(),
                context.getOperatorUserId(), requestId);
        if (previous != null) {
            if (!CROPPED_SOURCE_TYPE.equals(previous.getSourceType())
                    || !Objects.equals(previous.getIngestRequestHash(), requestHash)) {
                throw new BusinessException(Code.MATERIAL_IMAGE_REQUEST_CONFLICT);
            }
            return referenceRow(context, previous);
        }
        try {
            var sourceImage = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(source.bytes()));
            if (sourceImage == null) throw new BusinessException(Code.MATERIAL_IMAGE_INVALID);
            var cropped = sourceImage.getSubimage(x, y, width, height);
            var output = new ByteArrayOutputStream();
            String format = "image/png".equals(source.image().contentType()) ? "png" : "jpg";
            if (!javax.imageio.ImageIO.write(cropped, format, output)) {
                throw new BusinessException(Code.MATERIAL_IMAGE_INVALID);
            }
            cropped.flush();
            return persistCroppedImage(context, requestId, source.image(), output.toByteArray(),
                    x, y, width, height, requestHash);
        } catch (IOException | RuntimeException exception) {
            if (exception instanceof BusinessException business) throw business;
            throw new BusinessException(Code.MATERIAL_IMAGE_INVALID);
        }
    }

    private ImmutableImageRefDTO persistCroppedImage(WorkspaceRequestContext context, String requestId,
            ImmutableImageRefDTO source, byte[] bytes, int x, int y, int width, int height, String requestHash) {
        MaterialImageInspectionDTO image = inspectionService.inspect(bytes);
        String checksum = DigestUtil.sha256Hex(bytes);
        var stored = storageService.uploadBytes(context.getWorkspaceId(), ObjectStorageService.IMMUTABLE_IMAGE_SCENE,
                "image." + image.suffix(), image.contentType(), bytes);
        if (stored == null || !checksum.equals(stored.checksum()) || stored.sizeBytes() != bytes.length) {
            throw new BusinessException(Code.OBJECT_STORAGE_UPLOAD_FAILED);
        }
        var row = new TbMediaAsset();
        row.setId(identifierGenerator.nextId(row).longValue());
        row.setWorkspaceId(context.getWorkspaceId());
        row.setAssetType(ASSET_TYPE);
        row.setSourceType(CROPPED_SOURCE_TYPE);
        row.setStorageKind(ObjectStorageService.STORAGE_KIND);
        row.setStorageKey(stored.storageKey());
        row.setFileName("cropped-" + source.assetId() + "-" + requestId + "." + image.suffix());
        row.setContentType(image.contentType());
        row.setSizeBytes((long) bytes.length);
        row.setChecksum(checksum);
        row.setWidth(image.width());
        row.setHeight(image.height());
        row.setImmutable(true);
        row.setIngestRequestId(requestId);
        row.setIngestRequestHash(requestHash);
        row.setStatus(ACTIVE_STATUS);
        row.setVersion(0L);
        row.setDeleted(0);
        row.setCreateUserId(context.getOperatorUserId());
        row.setUpdateUserId(context.getOperatorUserId());
        row.setMetaJson(JsonPayloads.toJsonString(JsonPayloads.objectNode().set("crop",
                JsonPayloads.objectNode().put("sourceAssetId", source.assetId())
                        .put("sourceChecksum", source.checksum()).put("x", x).put("y", y)
                        .put("width", width).put("height", height)
                        .put("requestHash", requestHash))));
        var transaction = new TransactionTemplate(transactionManager);
        return Objects.requireNonNull(transaction.execute(status -> {
            requireWrite(context);
            if (assetMapper.insertImmutableImageIfAbsent(row) == 0) {
                var existing = assetMapper.findImageIngestByRequest(context.getWorkspaceId(),
                        context.getOperatorUserId(), requestId);
                if (existing == null) throw new BusinessException(Code.MATERIAL_IMAGE_REQUEST_CONFLICT);
                return replay(context, existing, requestHash, CROPPED_SOURCE_TYPE);
            }
            auditService.recordWorkspaceAction(context, AUDIT_RESOURCE, row.getId(), CROP_ACTION, "", ACTIVE_STATUS,
                    JsonPayloads.objectNode().put("sourceAssetId", source.assetId()).put("checksum", checksum)
                            .put("x", x).put("y", y).put("width", width).put("height", height));
            return referenceRow(context, row);
        }));
    }

    private String cropRequestHash(ImmutableImageRefDTO source, int x, int y, int width, int height) {
        return DigestUtil.sha256Hex(JsonPayloads.toJsonString(JsonPayloads.objectNode()
                .put("action", CROP_ACTION).put("sourceAssetId", source.assetId())
                .put("sourceChecksum", source.checksum()).put("x", x).put("y", y)
                .put("width", width).put("height", height)));
    }

    private String evidenceRequestHash(TbMediaAsset row) {
        if (CROPPED_SOURCE_TYPE.equals(row.getSourceType())) {
            var crop = JsonPayloads.parseJson(row.getMetaJson()).path("crop");
            if (!crop.isObject() || !crop.path("sourceAssetId").canConvertToLong()
                    || !crop.path("sourceChecksum").asText().matches(CHECKSUM_PATTERN)
                    || !crop.path("x").canConvertToInt() || !crop.path("y").canConvertToInt()
                    || !crop.path("width").canConvertToInt() || !crop.path("height").canConvertToInt()) {
                throw new BusinessException(Code.MATERIAL_IMAGE_DATA_INVALID);
            }
            if (crop.path("requestHash").asText().matches(CHECKSUM_PATTERN)) {
                return crop.path("requestHash").asText();
            }
            // 兼容已经登记的旧裁切资产；新裁切请求必须使用完整内容层指纹。
            return cropRequestHash(crop);
        }
        String action = ARCHIVED_SOURCE_TYPE.equals(row.getSourceType()) ? ARCHIVE_ACTION
                : SOURCE_TYPE.equals(row.getSourceType()) ? UPLOAD_ACTION : GENERATE_ACTION;
        String baseHash = requestHash(action, row.getFileName(), row.getContentType(), row.getSizeBytes(),
                row.getChecksum(), row.getWidth(), row.getHeight());
        return ARCHIVED_SOURCE_TYPE.equals(row.getSourceType())
                ? archiveRequestHash(baseHash, archiveProvenance(row)) : baseHash;
    }

    private String cropRequestHash(JsonNode crop) {
        return DigestUtil.sha256Hex(JsonPayloads.toJsonString(JsonPayloads.objectNode()
                .put("action", CROP_ACTION)
                .put("sourceAssetId", crop.path("sourceAssetId").asLong())
                .put("sourceChecksum", crop.path("sourceChecksum").asText())
                .put("x", crop.path("x").asInt()).put("y", crop.path("y").asInt())
                .put("width", crop.path("width").asInt()).put("height", crop.path("height").asInt())));
    }

    private JsonNode archiveProvenance(TbMediaAsset row) {
        var root = JsonPayloads.parseJson(row.getMetaJson());
        var value = root == null ? JsonPayloads.objectNode() : root.path("legacyArchive");
        if (!value.isObject() || !value.path("assetId").isTextual()
                || !value.path("sourceHash").asText().matches(CHECKSUM_PATTERN)) {
            throw new BusinessException(Code.MATERIAL_IMAGE_DATA_INVALID);
        }
        if (value.path("assetId").asText().isEmpty()) {
            String key = storageService.storageKey(row.getWorkspaceId(), value.path("storageKey").asText());
            var context = WorkspaceRequestContext.builder().workspaceId(row.getWorkspaceId()).build();
            if (!value.path("sourceHash").asText().equals(legacyObjectHash(context, key))) {
                throw new BusinessException(Code.MATERIAL_IMAGE_DATA_INVALID);
            }
        } else if (!value.path("assetId").asText().matches("[1-9][0-9]{0,18}") || value.has("storageKey")) {
            throw new BusinessException(Code.MATERIAL_IMAGE_DATA_INVALID);
        }
        return value;
    }

    private String archiveRequestHash(String baseHash, JsonNode provenance) {
        var value = JsonPayloads.objectNode().put("imageHash", baseHash)
                .put("assetId", provenance.path("assetId").asText()).put("sourceHash", provenance.path("sourceHash").asText());
        if (provenance.path("assetId").asText().isEmpty()) value.put("storageKey", provenance.path("storageKey").asText());
        return DigestUtil.sha256Hex(JsonPayloads.toJsonString(value));
    }

    /** 指纹包含所有原件定位和证据字段；缺失的历史证据由解码补齐，不把声明当作原图事实。 */
    private String legacyHash(WorkspaceRequestContext context, TbMediaAsset row) {
        if (row == null || !Objects.equals(row.getWorkspaceId(), context.getWorkspaceId())
                || !Objects.equals(row.getDeleted(), 0) || Boolean.TRUE.equals(row.getImmutable())
                || !ASSET_TYPE.equals(row.getAssetType()) || !ACTIVE_STATUS.equals(row.getStatus())
                || row.getStorageKind() == null
                || !Set.of(ObjectStorageService.STORAGE_KIND, LEGACY_STORAGE_KIND).contains(row.getStorageKind())) {
            throw new BusinessException(Code.MATERIAL_IMAGE_DATA_INVALID);
        }
        String key = storageService.storageKey(context.getWorkspaceId(), row.getStorageKey());
        storageService.requireNonImmutableImage(key);
        return DigestUtil.sha256Hex(JsonPayloads.toJsonString(JsonPayloads.objectNode()
                .put("assetId", row.getId().toString()).put("workspaceId", row.getWorkspaceId().toString())
                .put("contentItemId", Objects.toString(row.getContentItemId(), ""))
                .put("storageKey", key).put("fileName", row.getFileName()).put("sourceType", row.getSourceType())
                .put("contentType", row.getContentType()).put("sizeBytes", row.getSizeBytes())
                .put("checksum", row.getChecksum()).put("width", row.getWidth()).put("height", row.getHeight())
                .put("version", row.getVersion())));
    }

    private String requestHash(String action, String fileName, String contentType, long sizeBytes, String checksum, int width, int height) {
        return DigestUtil.sha256Hex(JsonPayloads.toJsonString(JsonPayloads.objectNode().put("schemaVersion", SCHEMA_VERSION)
                .put("action", action).put("fileName", fileName).put("contentType", contentType)
                .put("sizeBytes", sizeBytes).put("checksum", checksum).put("width", width).put("height", height)));
    }

    private String requireFileName(String value) {
        if (value == null || value.isBlank() || value.length() > MAX_FILE_NAME_CHARS
                || value.contains("/") || value.contains("\\") || value.codePoints().anyMatch(Character::isISOControl)
                || !StandardCharsets.UTF_8.newEncoder().canEncode(value)) {
            throw new BusinessException(Code.MATERIAL_IMAGE_INVALID);
        }
        return value;
    }

    private boolean matchesSuffix(String fileName, String contentType) {
        String suffix = fileName.substring(fileName.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        return "image/png".equals(contentType) ? "png".equals(suffix) : Set.of("jpg", "jpeg").contains(suffix);
    }

    private String mime(String value) {
        try {
            var type = MediaType.parseMediaType(value);
            return type.getType().toLowerCase(Locale.ROOT) + "/" + type.getSubtype().toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException exception) {
            throw new BusinessException(Code.MATERIAL_IMAGE_INVALID);
        }
    }

    private void requireRead(WorkspaceRequestContext context) {
        if (context == null) throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.MATERIAL_READ);
    }

    private void requireWrite(WorkspaceRequestContext context) {
        requireRead(context);
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.MATERIAL_WRITE);
    }
}
