package com.pip.studio.module.inspiration.service.admin;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.inspiration.entity.TbInspirationIndustry;
import com.pip.studio.module.inspiration.mapper.TbInspirationConfigProfileMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationIndustryMapper;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminIndustryListForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminIndustryPreviewForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminIndustrySaveForm;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminIndustryPreviewVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminIndustryVO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotTextClassifier;
import com.pip.studio.module.inspiration.service.ops.HotspotCacheService;
import com.pip.studio.module.inspiration.service.ops.InspirationNewsConfigService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** 管理内容行业目录和识别词库；不修改来源分类、历史内容或用户订阅目录。 */
@Service
@RequiredArgsConstructor
public class InspirationAdminIndustryService {
    /** 内容分类作用域，与 source 目录严格隔离。 */
    private static final String CONTENT = "content";
    private final TbInspirationIndustryMapper industryMapper;
    private final TbInspirationConfigProfileMapper configMapper;
    private final InspirationNewsConfigService configService;
    private final HotspotTextClassifier classifier;
    private final AuditLogService auditLogService;
    private final HotspotCacheService cacheService;

    /** 物理分页读取当前目录；不读取所有行业后在内存分页。 */
    public PageResponseVO<InspirationAdminIndustryVO> list(InspirationAdminIndustryListForm form) {
        String keyword = JsonPayloads.text(form.getKeyword());
        var query = contentQuery()
                .like(!keyword.isBlank(), TbInspirationIndustry::getIndustryName, keyword)
                .eq(form.getEnabled() != null, TbInspirationIndustry::getLifecycleStatus,
                        Boolean.TRUE.equals(form.getEnabled()) ? "active" : "disabled")
                .orderByAsc(TbInspirationIndustry::getSortWeight).orderByAsc(TbInspirationIndustry::getId);
        var page = industryMapper.selectPage(new Page<>(form.getPage(), form.getPageSize()), query);
        return new PageResponseVO<>(page.getRecords().stream().map(this::toVO).toList(), page.getTotal());
    }

    /** 保存当前行业及词库，校验并发和作用域，与审计同事务提交，不要求修改原因。 */
    @Transactional(rollbackFor = Exception.class)
    public InspirationAdminIndustryVO save(InspirationAdminIndustrySaveForm form, Long operatorUserId) {
        if (operatorUserId == null || operatorUserId <= 0) throw new BusinessException(Code.INSP_ADMIN_FORBIDDEN);
        configMapper.lockGlobalPolicy("industry_dictionary");
        TbInspirationIndustry current = form.getIndustryId() == null ? null : requireContentIndustry(form.getIndustryId());
        if (current != null && !Objects.equals(current.getVersion(), form.getExpectedVersion())) {
            throw new BusinessException(Code.INSP_VERSION_CONFLICT);
        }
        String name = form.getName().trim();
        if (industryMapper.selectCount(contentQuery().eq(TbInspirationIndustry::getIndustryName, name)
                .ne(current != null, TbInspirationIndustry::getId, form.getIndustryId())) > 0) {
            throw new BusinessException(Code.INSP_DUPLICATE_IDENTITY, "已有同名行业，请编辑现有行业");
        }
        var before = current == null ? JsonPayloads.objectNode() : JsonPayloads.toJsonNode(toVO(current));
        TbInspirationIndustry row = apply(form, current);
        row.setOperatorUserId(operatorUserId);
        if (current == null) {
            row.setId(IdWorker.getId());
            row.setIndustryKey("industry_" + row.getId());
            row.setPathKey(row.getIndustryKey());
            row.setLevel(1);
            row.setVersion(0L);
            industryMapper.insert(row);
        } else if (industryMapper.updateById(row) != 1) {
            throw new BusinessException(Code.INSP_VERSION_CONFLICT);
        }
        var result = toVO(row);
        var summary = JsonPayloads.objectNode();
        summary.set("before", before);
        summary.set("after", JsonPayloads.toJsonNode(result));
        auditLogService.recordSystemAction(operatorUserId, "inspiration_industry", row.getId(),
                "inspiration.industry.save", current == null ? "new" : "current", "current",
                "succeeded", "200", summary);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    cacheService.invalidateHotspotViewCaches();
                }
            });
        } else cacheService.invalidateHotspotViewCaches();
        return result;
    }

    /** 用当前词库及可选草稿试分类；不落库、不采集、不改写历史标签。 */
    public InspirationAdminIndustryPreviewVO preview(InspirationAdminIndustryPreviewForm form) {
        List<TbInspirationIndustry> rows = new ArrayList<>(industryMapper.selectList(contentQuery()));
        if (form.getDraft() != null) {
            var draft = form.getDraft();
            var existing = draft.getIndustryId() == null ? null : rows.stream()
                    .filter(row -> row.getId().equals(draft.getIndustryId())).findFirst()
                    .orElseThrow(() -> new BusinessException(Code.INSP_RESOURCE_NOT_FOUND));
            var replacement = apply(draft, existing);
            if (existing == null) replacement.setIndustryKey("preview_draft");
            else rows.remove(existing);
            rows.add(replacement);
        }
        var policy = configService.effectiveConfig("industry");
        boolean enabled = policy.path("autoClassificationEnabled").asBoolean(true);
        int minimum = policy.path("minimumAutoConfidencePercent").asInt();
        var matches = classifier.compile(rows).classify(form.getTitle(), form.getSummary(), "");
        boolean accepted = enabled && !matches.isEmpty()
                && matches.getFirst().confidence().movePointRight(2).intValue() >= minimum;
        String selected = accepted ? matches.getFirst().industryName() : "";
        String message = !enabled ? "自动识别已关闭，以下仅展示匹配依据"
                : matches.isEmpty() ? "没有可用的行业规则"
                : !accepted ? "匹配结果未达到当前门槛，不会自动标注"
                : "fallback".equals(matches.getFirst().evidence()) ? "未命中关键词，归入兜底行业" : "将自动标注为“" + selected + "”";
        return new InspirationAdminIndustryPreviewVO(enabled, minimum, selected, message,
                matches.stream().map(match -> new InspirationAdminIndustryPreviewVO.Match(
                        match.industryName(), match.confidence().movePointRight(2).intValue(), match.matchedKeywords())).toList());
    }

    private TbInspirationIndustry apply(InspirationAdminIndustrySaveForm form, TbInspirationIndustry row) {
        if (row == null) {
            row = new TbInspirationIndustry();
            row.setClassificationScope(CONTENT);
        }
        if (HotspotTextClassifier.FALLBACK_INDUSTRY_KEY.equals(row.getIndustryKey()) && !Boolean.TRUE.equals(form.getEnabled())) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "兜底行业不能停用，可关闭前台显示");
        }
        List<String> keywords = normalizeWords(form.getKeywords());
        List<String> excluded = normalizeWords(form.getExcludedKeywords());
        List<String> ambiguous = normalizeWords(form.getAmbiguousKeywords());
        if (!keywords.containsAll(ambiguous)) throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "歧义词必须先包含在关键词中");
        if (keywords.stream().anyMatch(excluded::contains)) throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "包含词和排除词不能相同");
        row.setIndustryName(form.getName().trim());
        row.setDescription(form.getDescription().trim());
        row.setLifecycleStatus(Boolean.TRUE.equals(form.getEnabled()) ? "active" : "disabled");
        row.setVisible(form.getVisible());
        row.setSortWeight(form.getSortOrder());
        row.setMatchWeight(form.getMatchPriority());
        row.setKeywordJson(JsonPayloads.toTextArrayJson(keywords));
        row.setNegativeKeywordJson(JsonPayloads.toTextArrayJson(excluded));
        row.setAmbiguousTermsJson(JsonPayloads.toTextArrayJson(ambiguous));
        return row;
    }

    private List<String> normalizeWords(List<String> words) {
        return words.stream().map(word -> word.trim().toLowerCase(Locale.ROOT)).filter(word -> !word.isBlank()).distinct().toList();
    }

    private TbInspirationIndustry requireContentIndustry(Long id) {
        TbInspirationIndustry row = industryMapper.selectById(id);
        if (row == null || !CONTENT.equals(row.getClassificationScope())) throw new BusinessException(Code.INSP_RESOURCE_NOT_FOUND);
        return row;
    }

    private LambdaQueryWrapper<TbInspirationIndustry> contentQuery() {
        return new LambdaQueryWrapper<TbInspirationIndustry>().eq(TbInspirationIndustry::getClassificationScope, CONTENT);
    }

    private InspirationAdminIndustryVO toVO(TbInspirationIndustry row) {
        return new InspirationAdminIndustryVO(row.getId(), row.getVersion(), row.getIndustryName(), row.getDescription(),
                "active".equals(row.getLifecycleStatus()), Boolean.TRUE.equals(row.getVisible()),
                HotspotTextClassifier.FALLBACK_INDUSTRY_KEY.equals(row.getIndustryKey()),
                row.getSortWeight() == null ? 0 : row.getSortWeight(), row.getMatchWeight() == null ? 0 : row.getMatchWeight(),
                JsonPayloads.parseTextArray(row.getKeywordJson()), JsonPayloads.parseTextArray(row.getNegativeKeywordJson()),
                JsonPayloads.parseTextArray(row.getAmbiguousTermsJson()));
    }
}
