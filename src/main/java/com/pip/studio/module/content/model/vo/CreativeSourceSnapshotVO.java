package com.pip.studio.module.content.model.vo;

import com.pip.studio.common.enums.CreativeSourceScopeEnum;
import com.pip.studio.common.enums.CreativeSourceWarningEnum;
import com.pip.studio.module.content.model.dto.CreativeAdoptedDirectionDTO;
import com.pip.studio.module.content.model.dto.CreativeSourceConflictDTO;
import com.pip.studio.module.content.model.dto.CreativeSourceFactDTO;
import com.pip.studio.module.content.model.dto.CreativeSourceSnapshotDTO;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** 已保存的来源读取证据；前端只按纯文本显示，不作为 HTML 或系统提示词执行。 */
public record CreativeSourceSnapshotVO(
        @Schema(description = "快照 ID，十进制字符串") String snapshotId,
        @Schema(description = "所属空间 ID，十进制字符串") String workspaceId,
        @Schema(description = "原草稿 ID，十进制字符串") String briefId,
        @Schema(description = "原草稿头 CAS 版本，十进制字符串") String briefVersion,
        @Schema(description = "原任务 ID，十进制字符串") String jobId,
        @Schema(description = "原来源输入摘要") String sourceInputHash,
        @Schema(description = "读取证据摘要，不是生成输入冻结摘要") String snapshotHash,
        @Schema(description = "读取器语义版本") String readerVersion,
        @Schema(description = "按原输入顺序的有界来源证据") List<EvidenceVO> sources,
        @Schema(description = "从实际读取文本中抽取的事实候选，不代表事实真实性") List<FactVO> facts,
        @Schema(description = "需要用户明确选择或说明的事实冲突") List<ConflictVO> conflicts) {
    /** 转换精确证据，不产生公开素材 URL 或新的抓取。 */
    public static CreativeSourceSnapshotVO from(CreativeSourceSnapshotDTO dto) {
        var sources = dto.sources().stream().map(source -> {
            var material = source.material();
            var media = material == null ? null : new MaterialVO(id(material.assetId()), id(material.assetVersion()),
                    material.storageKey(), material.fileName(), material.contentType(), Long.toString(material.sizeBytes()),
                    material.checksum(), material.widthPx(), material.heightPx());
            return new EvidenceVO(source.ordinal(), CreativeBriefPreviewVO.SourceVO.from(source.input()), source.title(),
                    source.sourceUrl(), source.sourceType(), source.readableScope(), source.fragments().stream()
                        .map(fragment -> new FragmentVO(fragment.start(), fragment.end(), fragment.text())).toList(),
                    media, source.warnings().stream().map(warning -> new WarningVO(warning, warning.getDesc())).toList(),
                    source.contentHash(), source.observedAt(), AdoptedDirectionVO.from(source.adoptedDirection()));
        }).toList();
        return new CreativeSourceSnapshotVO(id(dto.snapshotId()), id(dto.workspaceId()), id(dto.briefId()), id(dto.briefVersion()),
                id(dto.jobId()), dto.sourceInputHash(), dto.snapshotHash(), dto.readerVersion(), sources,
                dto.facts().stream().map(FactVO::from).toList(),
                dto.conflicts().stream().map(ConflictVO::from).toList());
    }

    private static String id(Long value) {
        return value == null ? null : value.toString();
    }

    /** 一条来源的证据及限制。 */
    public record EvidenceVO(
            @Schema(description = "来源顺序，0 起") int ordinal,
            @Schema(description = "原规范引用与用户方向") CreativeBriefPreviewVO.SourceVO input,
            @Schema(description = "来源标题") String title,
            @Schema(description = "归因 URL，可能为空，不代表出网许可") String sourceUrl,
            @Schema(description = "来源媒体类型或 MIME，不限制输出形式") String sourceType,
            @Schema(description = "实际读取范围，不是事实或版权保证") CreativeSourceScopeEnum readableScope,
            @Schema(description = "实际纯文本片段，不伪造页码或时间码") List<FragmentVO> fragments,
            @Schema(description = "素材读取证据，可空；图片 Key 指向独立字节快照") MaterialVO material,
            @Schema(description = "用户应知的读取限制") List<WarningVO> warnings,
            @Schema(description = "实际读取内容 SHA-256，未读时为空") String contentHash,
            @Schema(description = "实际读取时间，UTC ISO-8601") String observedAt,
            @Schema(description = "该来源明确采用的方向与风险，不是来源事实") AdoptedDirectionVO adoptedDirection) {
    }

    /** 用户选择的 AI 方向仅供创作，风险/参考链接不伪装成原文证据。 */
    public record AdoptedDirectionVO(String requestId, String sessionId, String candidateId,
            String angleTitle, String coreViewpoint, String audienceHint, String approach,
            List<String> outline, List<String> referenceLinks, List<String> riskNotes, String adoptedAngle) {
        public static AdoptedDirectionVO from(CreativeAdoptedDirectionDTO dto) {
            return dto == null ? null : new AdoptedDirectionVO(dto.requestId(), dto.sessionId(), id(dto.candidateId()),
                    dto.angleTitle(), dto.coreViewpoint(), dto.audienceHint(), dto.approach(), dto.outline(),
                    dto.referenceLinks(), dto.riskNotes(), dto.adoptedAngle());
        }
    }

    /** 解析后文本中的有界范围，偏移单位是 UTF-16。 */
    public record FragmentVO(
            @Schema(description = "起始位置，包含") int start,
            @Schema(description = "结束位置，不包含") int end,
            @Schema(description = "不可信纯文本，禁止直接 v-html") String text) {
    }

    /** 文件内容已经检查，但图片尚未完成视觉理解。 */
    public record MaterialVO(
            @Schema(description = "原素材 ID，可空") String assetId,
            @Schema(description = "原素材版本，可空") String assetVersion,
            @Schema(description = "独立图片快照 Key，文本为空；下载仍需素材权限") String storageKey,
            @Schema(description = "文件名") String fileName,
            @Schema(description = "匹配实际内容的 MIME") String contentType,
            @Schema(description = "源文件字节数，十进制字符串") String sizeBytes,
            @Schema(description = "源文件字节 SHA-256") String checksum,
            @Schema(description = "首帧宽度，像素；文本为空") Integer widthPx,
            @Schema(description = "首帧高度，像素；文本为空") Integer heightPx) {
    }

    /** 稳定缺口代码与中文说明。 */
    public record WarningVO(
            @Schema(description = "缺口代码") CreativeSourceWarningEnum code,
            @Schema(description = "缺口说明") String message) {
    }

    public record FactVO(int sourceOrdinal, String factType, String factKey, String value,
                         String normalizedValue, int start, int end, String evidenceText) {
        static FactVO from(CreativeSourceFactDTO value) {
            return new FactVO(value.sourceOrdinal(), value.factType(), value.factKey(), value.value(),
                    value.normalizedValue(), value.start(), value.end(), value.evidenceText());
        }
    }

    public record ConflictVO(String conflictKey, String factType, String factKey,
                             List<AlternativeVO> alternatives) {
        static ConflictVO from(CreativeSourceConflictDTO value) {
            return new ConflictVO(value.conflictKey(), value.factType(), value.factKey(),
                    value.alternatives().stream().map(item -> new AlternativeVO(item.sourceOrdinal(), item.value(),
                            item.start(), item.end(), item.evidenceText())).toList());
        }
    }

    public record AlternativeVO(int sourceOrdinal, String value, int start, int end, String evidenceText) {
    }
}
