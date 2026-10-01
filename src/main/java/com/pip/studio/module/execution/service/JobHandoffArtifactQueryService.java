package com.pip.studio.module.execution.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.execution.mapper.TbJobArtifactMapper;
import com.pip.studio.module.execution.model.dto.JobHandoffArtifactRefDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

/** execution 内部只读产物端口；避免发布恢复 Owner 反调 Job 编排而形成依赖环。 */
@Service
@RequiredArgsConstructor
public class JobHandoffArtifactQueryService {
    /** 发布材料的保留产物类型，普通 HTTP 不能创建。 */
    public static final String ARTIFACT_TYPE = "publish_handoff_manifest";
    /** 内联材料 JSON 最大 UTF-8 字节数。 */
    public static final int MAX_PAYLOAD_BYTES = 2_000_000;
    private final TbJobArtifactMapper artifacts;

    /**
     * 按 Owner 已核实的空间/Job 读取唯一原材料，不查询当前作品或重建产物。
     * @param workspaceId 由调用 Owner 核实的空间
     * @param jobId 由原 Attempt/Job 事实定位的任务
     * @return 原 JSON 与指纹；缺失返回 null，重复或损坏拒绝
     */
    public JobHandoffArtifactRefDTO find(Long workspaceId, Long jobId) {
        if (workspaceId == null || workspaceId <= 0 || jobId == null || jobId <= 0) {
            throw new BusinessException(Code.JOB_ARTIFACT_INVALID);
        }
        var rows = artifacts.selectHandoffArtifacts(workspaceId, jobId, ARTIFACT_TYPE);
        if (rows.isEmpty()) return null;
        if (rows.size() != 1) throw new BusinessException(Code.JOB_ARTIFACT_INVALID);
        var row = rows.getFirst();
        if (!Objects.equals(row.getWorkspaceId(), workspaceId) || !Objects.equals(row.getJobId(), jobId)
                || !Objects.equals(row.getDeleted(), 0) || !ARTIFACT_TYPE.equals(row.getArtifactType())
                || !"inline".equals(row.getStorageKind()) || !"".equals(row.getStorageKey())
                || !"application/json".equals(row.getContentType()) || !"ready".equals(row.getStatus())
                || row.getPayloadJson() == null || row.getPayloadJson().length() > MAX_PAYLOAD_BYTES
                || row.getChecksum() == null || !row.getChecksum().matches("[a-f0-9]{64}")) {
            throw new BusinessException(Code.JOB_ARTIFACT_INVALID);
        }
        byte[] bytes = row.getPayloadJson().getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_PAYLOAD_BYTES || !Objects.equals(row.getSizeBytes(), (long) bytes.length)
                || !row.getChecksum().equals(DigestUtil.sha256Hex(bytes))) {
            throw new BusinessException(Code.JOB_ARTIFACT_INVALID);
        }
        return new JobHandoffArtifactRefDTO(row.getId(), jobId, row.getCommandId(),
                row.getChecksum(), row.getPayloadJson());
    }
}
