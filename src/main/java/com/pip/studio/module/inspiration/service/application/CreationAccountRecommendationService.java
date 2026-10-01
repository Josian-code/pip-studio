package com.pip.studio.module.inspiration.service.application;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PublishCapabilityStatusEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.service.AccountMatchFeatureService;
import com.pip.studio.module.account.service.PlatformAccountService;
import com.pip.studio.module.inspiration.model.dto.CreationAccountSuggestionDTO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotLiveQueryService;
import com.pip.studio.module.publish.service.PlatformCapabilityQueryService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;

/** 来源到真实账号的只读编排；来源类型不决定目标创作形式。 */
@Service
@RequiredArgsConstructor
public class CreationAccountRecommendationService {
    /** 仅对召回前二十四个账号作场景实况复核。 */
    private static final int CANDIDATE_CHECK_LIMIT = 24;
    /** 每次至多推荐十个不同发布平台。 */
    private static final int PLATFORM_LIMIT = 10;
    /** 单账号只读取前五十个场景，超过时由原选择器分页浏览。 */
    private static final int SCENE_LIMIT = 50;

    private final SubscriptionQueryFacade subscriptionQueryFacade;
    private final HotspotLiveQueryService hotspotQueryService;
    private final PlatformAccountService accountService;
    private final AccountMatchFeatureService matchFeatures;
    private final PlatformCapabilityQueryService capabilityService;

    /**
     * 对一个明确的订阅条目或热点推荐账号；不保存来源、选择目标、生成或调用平台。
     *
     * @param context 当前 Workspace 与真实操作者
     * @param channelItemId 本人可阅读的订阅条目 ID，和热点 ID 二选一
     * @param hotspotItemId 可访问的热点 ID，和订阅 ID 二选一
     * @return 有界、按平台去重的账号建议；空结果可使用手动账号选择器
     */
    public List<CreationAccountSuggestionDTO> recommend(WorkspaceRequestContext context,
            Long channelItemId, Long hotspotItemId) {
        if ((channelItemId != null) == (hotspotItemId != null)
                || channelItemId != null && channelItemId <= 0
                || hotspotItemId != null && hotspotItemId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        String title;
        String summary;
        if (channelItemId != null) {
            var source = subscriptionQueryFacade.subscriptionDetail(context, channelItemId);
            if (source.getChannelId() == null) {
                throw new BusinessException(Code.RESOURCE_NOT_FOUND);
            }
            title = source.getTitle();
            summary = source.getSummary();
        } else {
            var detail = hotspotQueryService.detail(hotspotItemId);
            title = detail.getItem().getDisplayTitle() == null || detail.getItem().getDisplayTitle().isBlank()
                    ? detail.getItem().getTitle() : detail.getItem().getDisplayTitle();
            summary = detail.getItem().getSummary();
        }
        var terms = matchFeatures.terms(title, summary);
        var candidates = accountService.recommendationCandidates(context, null, terms);
        var selected = new LinkedHashMap<String, CreationAccountSuggestionDTO>();
        for (var account : candidates.stream().limit(CANDIDATE_CHECK_LIMIT).toList()) {
            var capability = capabilityService.detail(context, account.id(), null, null, null, 1, SCENE_LIMIT);
            var scenes = capability.records().stream().filter(scene ->
                    ("article".equals(scene.scene().contentType()) || "image".equals(scene.scene().contentType()))
                            && scene.create().status() != PublishCapabilityStatusEnum.BLOCKED
                            && scene.prepare().status() != PublishCapabilityStatusEnum.BLOCKED
                            && scene.adapter() != null && scene.adapter().preparationIntegrated()).toList();
            if (scenes.isEmpty()) {
                continue;
            }
            var contentTypes = scenes.stream().map(scene -> scene.scene().contentType()).distinct().toList();
            var attention = scenes.stream().flatMap(scene -> scene.submit().blockedReasons().stream())
                    .map(reason -> reason.getDesc()).distinct().toList();
            var result = new CreationAccountSuggestionDTO(account.id(), account.platformKey(),
                    account.platformName(), account.name(), account.audienceSummary(), contentTypes,
                    matchFeatures.reasons(account, terms), attention);
            var prior = selected.get(account.platformKey());
            if (prior == null || prior.attentionReasons().size() > result.attentionReasons().size()) {
                selected.put(account.platformKey(), result);
            }
            if (selected.size() >= PLATFORM_LIMIT) {
                break;
            }
        }
        return List.copyOf(selected.values());
    }
}
