package com.pip.studio.module.inspiration.service.hotspot;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.entity.TbInspirationIndustry;
import com.pip.studio.module.inspiration.entity.TbHotspotItem;
import com.pip.studio.module.inspiration.entity.TbInspirationIndustryRelation;
import com.pip.studio.module.inspiration.mapper.TbInspirationIndustryMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationIndustryRelationMapper;
import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotItemIndustryCorrectionDTO;
import com.pip.studio.module.inspiration.model.dto.HotspotItemIndustryCorrectionUpdate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 热点人工修正服务，负责管理员对热点条目的行业标签修正和展示标签同步。
 */
@Service
@RequiredArgsConstructor
public class HotspotIndustryCorrectionService {

    /**
     * 管理员单次可人工修正的行业数量上限。
     */
    private static final int MAX_MANUAL_INDUSTRY_COUNT = 3;
    /**
     * 管理员人工修正的行业置信度。
     */
    private static final BigDecimal MANUAL_INDUSTRY_CONFIDENCE = new BigDecimal("1.00");
    /**
     * 管理员人工修正的分类证据。
     */
    private static final String MANUAL_INDUSTRY_EVIDENCE = "{\"source\":\"manual:admin\"}";
    /**
     * 管理员人工修正的分类器版本。
     */
    private static final String MANUAL_INDUSTRY_CLASSIFIER_VERSION = "manual-v1";
    /**
     * 管理员人工修正的分类来源。
     */
    private static final String TARGET_TYPE_HOTSPOT_ITEM = "hotspot_item";
    /**
     * 管理员人工修正的匹配方式。
     */
    private static final String MATCH_TYPE_MANUAL = "manual";
    /**
     * 管理员人工修正原因。
     */
    private static final String MANUAL_CORRECTION_REASON = "admin_manual_correction";

    private final TbHotspotItemMapper itemMapper;
    private final TbInspirationIndustryMapper industryMapper;
    private final TbInspirationIndustryRelationMapper industryRelationMapper;

    /**
     * 管理员人工修正热点行业分类。该方法替换当前热点的人工修正结果，并立即同步热点主表展示标签。
     *
     * @param itemId 热点条目 ID
     * @param update 行业修正请求
     * @return 修正后的行业分类结果
     */
    @Transactional(rollbackFor = Exception.class)
    public HotspotItemIndustryCorrectionDTO correctItemIndustries(Long itemId, HotspotItemIndustryCorrectionUpdate update) {
        TbHotspotItem item = requireHotspotItem(itemId);
        List<String> industryKeys = normalizedManualIndustryKeys(update == null ? null : update.getIndustryKeys());
        if (industryKeys.isEmpty()) {
            throw new BusinessException(Code.REQUEST_BODY_INVALID);
        }
        Map<String, TbInspirationIndustry> industries = activeIndustries(industryKeys);
        if (industries.size() != industryKeys.size()) {
            throw new BusinessException(Code.REQUEST_BODY_INVALID);
        }
        Long operatorUserId = update == null ? null : update.getOperatorUserId();
        if (operatorUserId == null || operatorUserId <= 0) {
            throw new BusinessException(Code.REQUEST_BODY_INVALID);
        }
        industryRelationMapper.delete(new LambdaQueryWrapper<TbInspirationIndustryRelation>()
                .eq(TbInspirationIndustryRelation::getTargetType, TARGET_TYPE_HOTSPOT_ITEM)
                .eq(TbInspirationIndustryRelation::getTargetId, item.getId())
                .eq(TbInspirationIndustryRelation::getMatchType, MATCH_TYPE_MANUAL));
        List<HotspotItemIndustryCorrectionDTO.Industry> resultIndustries = new ArrayList<>();
        for (int index = 0; index < industryKeys.size(); index++) {
            String key = industryKeys.get(index);
            TbInspirationIndustry industry = industries.get(key);
            TbInspirationIndustryRelation itemIndustry = new TbInspirationIndustryRelation();
            itemIndustry.setTargetType(TARGET_TYPE_HOTSPOT_ITEM);
            itemIndustry.setTargetId(item.getId());
            itemIndustry.setTargetFingerprint(item.getItemFingerprint());
            itemIndustry.setIndustryId(industry.getId());
            itemIndustry.setPrimary(index == 0);
            itemIndustry.setMatchType(MATCH_TYPE_MANUAL);
            itemIndustry.setConfidence(MANUAL_INDUSTRY_CONFIDENCE);
            itemIndustry.setEvidenceJson(MANUAL_INDUSTRY_EVIDENCE);
            itemIndustry.setClassifierVersion(MANUAL_INDUSTRY_CLASSIFIER_VERSION);
            itemIndustry.setOperatorUserId(operatorUserId);
            itemIndustry.setCorrectedTime(LocalDateTime.now());
            itemIndustry.setCorrectionReason(MANUAL_CORRECTION_REASON);
            industryRelationMapper.insert(itemIndustry);
            resultIndustries.add(toCorrectionIndustry(itemIndustry, industry));
        }
        return HotspotItemIndustryCorrectionDTO.builder()
                .itemId(item.getId())
                .industries(resultIndustries)
                .build();
    }

    private TbHotspotItem requireHotspotItem(Long itemId) {
        if (itemId == null || itemId <= 0) {
            throw new BusinessException(Code.HOTSPOT_NOT_FOUND);
        }
        TbHotspotItem item = itemMapper.selectForIndustryCorrection(itemId);
        if (item == null) {
            throw new BusinessException(Code.HOTSPOT_NOT_FOUND);
        }
        return item;
    }

    private List<String> normalizedManualIndustryKeys(List<String> industryKeys) {
        LinkedHashSet<String> keys = new LinkedHashSet<>();
        if (industryKeys == null) {
            return List.of();
        }
        for (String rawKey : industryKeys) {
            String key = clean(rawKey).toLowerCase(Locale.ROOT).replace("-", "_");
            if (!key.isBlank()) {
                keys.add(key);
            }
            if (keys.size() >= MAX_MANUAL_INDUSTRY_COUNT) {
                break;
            }
        }
        return new ArrayList<>(keys);
    }

    private Map<String, TbInspirationIndustry> activeIndustries(List<String> industryKeys) {
        if (industryKeys == null || industryKeys.isEmpty()) {
            return Map.of();
        }
        Map<String, TbInspirationIndustry> result = new LinkedHashMap<>();
        industryMapper.selectList(new LambdaQueryWrapper<TbInspirationIndustry>()
                        .eq(TbInspirationIndustry::getClassificationScope, "content")
                        .in(TbInspirationIndustry::getIndustryKey, industryKeys)
                        .eq(TbInspirationIndustry::getLifecycleStatus, "active"))
                .forEach(industry -> result.put(clean(industry.getIndustryKey()).toLowerCase(Locale.ROOT), industry));
        return result;
    }

    private HotspotItemIndustryCorrectionDTO.Industry toCorrectionIndustry(TbInspirationIndustryRelation row, TbInspirationIndustry industry) {
        return HotspotItemIndustryCorrectionDTO.Industry.builder()
                .key(clean(industry == null ? "" : industry.getIndustryKey()).toLowerCase(Locale.ROOT))
                .label(firstNotBlank(industry == null ? "" : industry.getIndustryName(), industry == null ? "" : industry.getIndustryKey()))
                .confidence(row.getConfidence())
                .evidence(JsonPayloads.valueOrEmpty(row.getEvidenceJson()))
                .classifierVersion(JsonPayloads.valueOrEmpty(row.getClassifierVersion()))
                .classifiedBy(JsonPayloads.valueOrEmpty(row.getMatchType()))
                .manualCorrected(MATCH_TYPE_MANUAL.equals(row.getMatchType()))
                .build();
    }

    private String clean(String value) {
        return JsonPayloads.valueOrEmpty(value).trim();
    }

    private String firstNotBlank(String... values) {
        for (String value : values) {
            String text = JsonPayloads.valueOrEmpty(value);
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }
}
