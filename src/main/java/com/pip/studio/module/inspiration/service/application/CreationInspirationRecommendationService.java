package com.pip.studio.module.inspiration.service.application;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PublishCapabilityReasonEnum;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.service.AccountMatchFeatureService;
import com.pip.studio.module.content.model.dto.CreativeBriefPreviewDTO;
import com.pip.studio.module.content.model.form.CreativeBriefPreviewForm;
import com.pip.studio.module.content.service.CreativeBriefService;
import com.pip.studio.common.enums.CreationModeEnum;
import com.pip.studio.module.inspiration.model.dto.CreationHotspotSuggestionDTO;
import com.pip.studio.module.inspiration.model.dto.CreationInspirationSuggestionDTO;
import com.pip.studio.module.inspiration.model.form.HotspotListForm;
import com.pip.studio.module.inspiration.model.form.InspirationSubscriptionListForm;
import com.pip.studio.module.inspiration.service.hotspot.HotspotLiveQueryService;
import com.pip.studio.module.publish.service.PlatformCapabilityQueryService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

/** 账号画像到本人已订阅灵感的有界只读推荐；实际采用仍走 Brief 来源链。 */
@Service
@RequiredArgsConstructor
public class CreationInspirationRecommendationService {
    /** 每个画像方向最多读取二十条订阅结果，数据库负责物理限制。 */
    private static final int QUERY_LIMIT = 20;
    /** 单次最多展示十二条推荐，剩余来源仍可手动搜索。 */
    private static final int RESULT_LIMIT = 12;
    /** 每次最多八个本次创作方向；各维度独立留额，避免长目标挤掉领域与受众。 */
    private static final int DIRECTION_LIMIT = 8;
    /** 单页最多读取五十个真实场景。 */
    private static final int SCENE_LIMIT = 50;
    /** 尚未配置模型可以先选题；权限、未实现能力和未知原因不能由本地推荐绕过。 */
    private static final Set<PublishCapabilityReasonEnum> MODEL_BLOCKERS = Set.of(
            PublishCapabilityReasonEnum.MODEL_CONFIGURATION_MISSING,
            PublishCapabilityReasonEnum.MODEL_POLICY_DISABLED,
            PublishCapabilityReasonEnum.MODEL_ENDPOINT_UNAVAILABLE,
            PublishCapabilityReasonEnum.MODEL_ENDPOINT_CHANGED,
            PublishCapabilityReasonEnum.MODEL_PROTOCOL_UNSUPPORTED,
            PublishCapabilityReasonEnum.MODEL_PRICE_UNAVAILABLE);
    /** 订阅关键词最大长度，与既有搜索长度兼容。 */
    private static final int MAX_DIRECTION_LENGTH = 64;

    private final CreativeBriefService briefs;
    private final AccountMatchFeatureService matchFeatures;
    private final PlatformCapabilityQueryService capabilityService;
    private final SubscriptionQueryFacade subscriptionQueryFacade;
    private final HotspotLiveQueryService hotspotQueryService;

    /**
     * 按服务端合并后的本次目标、领域、栏目与受众推荐本人订阅；不保存 Brief 或调用模型。
     *
     * @param context 当前 Workspace 与真实操作者
     * @param form 本次输入及用户已看到的账号版本，不接收有效画像或权限证明
     * @return 最多十二项字面相关建议；同分保持各来源原有新鲜度顺序
     */
    public List<CreationInspirationSuggestionDTO> recommend(WorkspaceRequestContext context,
            CreativeBriefPreviewForm form) {
        var preview = preview(context, form);
        if (!canPrepareCreation(context, preview.input().accountId())) return List.of();
        var result = new LinkedHashMap<Long, CreationInspirationSuggestionDTO>();
        var scores = new LinkedHashMap<Long, Integer>();
        for (var direction : directions(preview)) {
            var query = new InspirationSubscriptionListForm();
            query.setLimit(QUERY_LIMIT);
            query.setKeyword(direction.keyword());
            var page = subscriptionQueryFacade.listSubscriptions(context, query);
            for (var item : page.getItems()) {
                if (item.getItemId() == null) continue;
                scores.merge(item.getItemId(), direction.weight(), Integer::sum);
                result.putIfAbsent(item.getItemId(), new CreationInspirationSuggestionDTO(item.getItemId(),
                        item.getChannelName(), item.getInspirationType(), item.getTitle(), direction.reason()));
            }
        }
        return result.values().stream().sorted(Comparator.comparingInt(
                (CreationInspirationSuggestionDTO item) -> scores.get(item.itemId())).reversed())
                .limit(RESULT_LIMIT).toList();
    }

    /**
     * 本次创作条件到公开热点的有界只读建议；不以来源形式限制作品，不触发采集或收费。
     *
     * @param context 当前 Workspace 与真实操作者
     * @param form 本次输入和明确账号版本
     * @return 按实际命中维度排序的建议，同分保持原热度/时间顺序
     */
    public List<CreationHotspotSuggestionDTO> recommendHotspots(WorkspaceRequestContext context,
            CreativeBriefPreviewForm form) {
        var preview = preview(context, form);
        if (!canPrepareCreation(context, preview.input().accountId())) return List.of();
        var result = new LinkedHashMap<Long, CreationHotspotSuggestionDTO>();
        var scores = new LinkedHashMap<Long, Integer>();
        for (var direction : directions(preview)) {
            var query = new HotspotListForm();
            query.setLimit(QUERY_LIMIT);
            query.setKeyword(direction.keyword());
            var page = hotspotQueryService.listHotspots(query);
            if (page.getItems() == null) continue;
            for (var item : page.getItems()) {
                if (item.getId() == null) continue;
                String title = item.getDisplayTitle() == null || item.getDisplayTitle().isBlank()
                        ? item.getTitle() : item.getDisplayTitle();
                String source = item.getPlatformName() == null || item.getPlatformName().isBlank()
                        ? item.getChannelName() : item.getPlatformName();
                scores.merge(item.getId(), direction.weight(), Integer::sum);
                result.putIfAbsent(item.getId(), new CreationHotspotSuggestionDTO(item.getId(), title,
                        source, direction.reason()));
            }
        }
        return result.values().stream().sorted(Comparator.comparingInt(
                (CreationHotspotSuggestionDTO item) -> scores.get(item.hotspotItemId())).reversed())
                .limit(RESULT_LIMIT).toList();
    }

    /** 使用内容 Owner 的当前画像、版本和临时覆盖语义，不能信任客户端合并的画像。 */
    private CreativeBriefPreviewDTO preview(WorkspaceRequestContext context, CreativeBriefPreviewForm form) {
        var preview = briefs.preview(context, form);
        if (preview.input().creationMode() != CreationModeEnum.SOCIAL || preview.input().accountId() == null)
            throw new BusinessException(Code.CREATIVE_BRIEF_INVALID);
        return preview;
    }

    /** 选题资格与发布准备分开；当前生产实现和成员权限由有效能力提供，未配置模型仍可准备。 */
    private boolean canPrepareCreation(WorkspaceRequestContext context, Long accountId) {
        var capabilities = capabilityService.detail(context, accountId, null, null, null, 1, SCENE_LIMIT);
        if (!capabilities.directoryBlockers().isEmpty()) return false;
        return capabilities.creationForms().stream().anyMatch(form -> form.productionImplemented()
                && (form.contentType() == CreationContentTypeEnum.ARTICLE
                    || form.contentType() == CreationContentTypeEnum.IMAGE)
                && (form.canCreate() || !form.blockedReasons().isEmpty()
                    && MODEL_BLOCKERS.containsAll(form.blockedReasons())));
    }

    /** 复用账号匹配的本地词提取；这是有界字面推荐，不把热度或匹配分当事实。 */
    private List<Direction> directions(CreativeBriefPreviewDTO preview) {
        var effective = preview.requirements().effective();
        var result = new LinkedHashMap<String, Direction>();
        matchFeatures.terms(preview.input().intent(), "").stream().limit(2)
                .forEach(term -> addDirection(result, term, "创作目标", 4));
        addDirection(result, effective.domain(), "本次领域", 3);
        effective.topics().stream().limit(3).forEach(term -> addDirection(result, term, "本次栏目", 3));
        matchFeatures.preferenceTerms(effective.audience(), 1)
                .forEach(term -> addDirection(result, term, "本次受众", 2));
        matchFeatures.preferenceTerms(effective.positioning(), 1)
                .forEach(term -> addDirection(result, term, "本次定位", 2));
        return result.isEmpty() ? List.of(new Direction("", "", 0)) : List.copyOf(result.values());
    }

    private void addDirection(LinkedHashMap<String, Direction> result, String term, String label, int weight) {
        if (term == null || term.isBlank() || result.size() >= DIRECTION_LIMIT) return;
        String keyword = term.strip();
        keyword = keyword.substring(0, Math.min(keyword.length(), MAX_DIRECTION_LENGTH));
        result.putIfAbsent(keyword, new Direction(keyword, label, weight));
    }

    private record Direction(String keyword, String label, int weight) {
        String reason() {
            return keyword.isEmpty() ? "本次方向尚未明确，请自行核对受众与定位"
                    : "与" + label + "「" + keyword + "」有字面关联";
        }
    }
}
